//! Direct-IP public DoH client (RFC 8484) for Cloudflare candidate discovery, ECH key fetching,
//! and anti-poisoning resolution of external hosts.
//!
//! Includes:
//! - Public IP validation (`is_public_ip`) blocking loopback/private/link-local/etc. targets.
//! - Pooled keep-alive HTTP/2 + HTTP/1.1 DoH clients per endpoint using a cached `Arc<ClientConfig>`.
//! - Hedged query dispatch (2 healthy endpoints first, falling back on delay or failure).
//! - Single-flight coalescing in `ExternalDnsCache` with cancellation-safe cleanup.

use crate::cfnet;
use crate::ech_tls;
use bytes::Bytes;
use hickory_proto::op::{Message, Query, ResponseCode};
use hickory_proto::rr::rdata::svcb::{SvcParamKey, SvcParamValue};
use hickory_proto::rr::{Name, RData, RecordType};
use http_body_util::{BodyExt, Full};
use hyper::client::conn::{http1, http2};
use hyper_util::rt::{TokioExecutor, TokioIo, TokioTimer};
use parking_lot::{Mutex, RwLock};
use rustls::pki_types::ServerName;
use std::collections::HashMap;
use std::future::Future;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr};
use std::pin::Pin;
use std::str::FromStr;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, OnceLock};
use std::time::{Duration, Instant};
use tokio::net::TcpStream;
use tokio::sync::watch;
use tokio::task::JoinSet;
use tokio_rustls::TlsConnector;

const DOH_H2_IDLE_TTL: Duration = Duration::from_secs(60);
const DOH_H1_IDLE_TTL: Duration = Duration::from_secs(30);
const DOH_H2_KEEPALIVE_INTERVAL: Duration = Duration::from_secs(20);
const DOH_H2_KEEPALIVE_TIMEOUT: Duration = Duration::from_secs(10);
const HEDGE_INITIAL_FANOUT: usize = 2;
const HEDGE_WAVE_SIZE: usize = 2;
const HEDGE_DELAY: Duration = Duration::from_millis(180);

#[derive(Clone, Copy, Debug)]
pub struct PublicDohEndpoint {
    pub name: &'static str,
    pub ip: IpAddr,
    pub sni: &'static str,
    pub path: &'static str,
}

/// All endpoints use IP literals with IP-SAN TLS certificates — never touched by system DNS.
pub const PUBLIC_DOH_ENDPOINTS: &[PublicDohEndpoint] = &[
    PublicDohEndpoint {
        name: "AliDNS-1",
        ip: IpAddr::V4(Ipv4Addr::new(223, 5, 5, 5)),
        sni: "dns.alidns.com",
        path: "/dns-query",
    },
    PublicDohEndpoint {
        name: "AliDNS-2",
        ip: IpAddr::V4(Ipv4Addr::new(223, 6, 6, 6)),
        sni: "dns.alidns.com",
        path: "/dns-query",
    },
    PublicDohEndpoint {
        name: "DNSPod-1",
        ip: IpAddr::V4(Ipv4Addr::new(1, 12, 12, 12)),
        sni: "doh.pub",
        path: "/dns-query",
    },
    PublicDohEndpoint {
        name: "DNSPod-2",
        ip: IpAddr::V4(Ipv4Addr::new(120, 53, 53, 53)),
        sni: "doh.pub",
        path: "/dns-query",
    },
    PublicDohEndpoint {
        name: "Cloudflare",
        ip: IpAddr::V4(Ipv4Addr::new(1, 1, 1, 1)),
        sni: "cloudflare-dns.com",
        path: "/dns-query",
    },
    PublicDohEndpoint {
        name: "Quad9",
        ip: IpAddr::V4(Ipv4Addr::new(9, 9, 9, 9)),
        sni: "dns.quad9.net",
        path: "/dns-query",
    },
];

/// Returns `true` only if `ip` is a globally routable public IP address.
/// Rejects loopback, private (RFC 1918 and IPv6 ULA), link-local, unspecified,
/// broadcast, documentation, multicast, CGNAT, reserved, and non-public IPv4-mapped IPv6 addresses.
pub fn is_public_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => is_public_ipv4(v4),
        IpAddr::V6(v6) => is_public_ipv6(v6),
    }
}

fn is_public_ipv4(v4: Ipv4Addr) -> bool {
    if v4.is_loopback()
        || v4.is_private()
        || v4.is_link_local()
        || v4.is_unspecified()
        || v4.is_broadcast()
        || v4.is_documentation()
        || v4.is_multicast()
    {
        return false;
    }
    let o = v4.octets();
    // 0.0.0.0/8 ("this network")
    if o[0] == 0 {
        return false;
    }
    // 100.64.0.0/10 (RFC 6598 Shared Address Space / CGNAT)
    if o[0] == 100 && (o[1] & 0b1100_0000) == 64 {
        return false;
    }
    // 192.0.0.0/24 (IETF Protocol Assignments)
    if o[0] == 192 && o[1] == 0 && o[2] == 0 {
        return false;
    }
    // 198.18.0.0/15 (Benchmarking)
    if o[0] == 198 && (o[1] & 0xfe) == 18 {
        return false;
    }
    // 240.0.0.0/4 (Reserved for future use)
    if o[0] >= 240 {
        return false;
    }
    true
}

fn is_public_ipv6(v6: Ipv6Addr) -> bool {
    // Handle IPv4-mapped IPv6 (::ffff:a.b.c.d) by checking the embedded IPv4 address.
    if let Some(v4) = v6.to_ipv4_mapped() {
        return is_public_ipv4(v4);
    }
    if v6.is_loopback() || v6.is_unspecified() || v6.is_multicast() {
        return false;
    }
    let s = v6.segments();
    // Only allow Global Unicast (2000::/3). This automatically rejects:
    // - ULA (fc00::/7)
    // - Link-local (fe80::/10)
    // - Site-local (fec0::/10)
    // - Deprecated IPv4-compatible (::/96)
    // - NAT64 well-known prefix (64:ff9b::/96)
    // - Discard-only (100::/64)
    if (s[0] & 0xe000) != 0x2000 {
        return false;
    }
    // 2001:db8::/32 (Documentation)
    if s[0] == 0x2001 && s[1] == 0x0db8 {
        return false;
    }
    // 2001:2::/48 (Benchmarking)
    if s[0] == 0x2001 && s[1] == 0x0002 && s[2] == 0 {
        return false;
    }
    // 2001:10::/28 and 2001:20::/28 (ORCHID / ORCHIDv2)
    if s[0] == 0x2001 && ((s[1] & 0xfff0) == 0x0010 || (s[1] & 0xfff0) == 0x0020) {
        return false;
    }
    true
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Verdict {
    Accept,
    Negative,
    Reject,
}

pub fn encode_dns_query(domain: &str, rtype: RecordType) -> Result<Vec<u8>, String> {
    let fqdn = if domain.ends_with('.') {
        domain.to_string()
    } else {
        format!("{domain}.")
    };
    let name = Name::from_str(&fqdn).map_err(|e| format!("bad domain {domain}: {e}"))?;
    let mut msg = Message::new();
    msg.add_query(Query::query(name, rtype));
    msg.set_recursion_desired(true);
    msg.to_vec().map_err(|e| format!("dns encode failed: {e}"))
}

// ---------------------------------------------------------------------------
// Pooled keep-alive DoH transport (H2 multiplexed + H1 keep-alive fallback)
// ---------------------------------------------------------------------------

struct PooledH2 {
    sender: http2::SendRequest<Full<Bytes>>,
    last_used: Mutex<Instant>,
}

struct PooledH1 {
    sender: http1::SendRequest<Full<Bytes>>,
    last_used: Instant,
}

enum DohSender {
    H2(Arc<PooledH2>),
    H1(PooledH1),
}

#[derive(Default)]
struct EndpointBucket {
    h2: Option<Arc<PooledH2>>,
    h1: Vec<PooledH1>,
    consecutive_failures: u32,
    last_failure: Option<Instant>,
}

struct DohPool {
    buckets: Mutex<HashMap<IpAddr, EndpointBucket>>,
    inflight_dials: Mutex<HashMap<IpAddr, watch::Receiver<Option<bool>>>>,
    dial_count: AtomicU64,
}

static DOH_POOL: OnceLock<DohPool> = OnceLock::new();

fn doh_pool() -> &'static DohPool {
    DOH_POOL.get_or_init(DohPool::new)
}

struct DialGuard<'a> {
    pool: &'a DohPool,
    ip: IpAddr,
    tx: Option<watch::Sender<Option<bool>>>,
}

impl<'a> DialGuard<'a> {
    fn finish(mut self, ok: bool) {
        self.pool.inflight_dials.lock().remove(&self.ip);
        if let Some(tx) = self.tx.take() {
            let _ = tx.send(Some(ok));
        }
    }
}

impl Drop for DialGuard<'_> {
    fn drop(&mut self) {
        if let Some(tx) = self.tx.take() {
            self.pool.inflight_dials.lock().remove(&self.ip);
            let _ = tx.send(Some(false));
        }
    }
}

impl DohPool {
    fn new() -> Self {
        Self {
            buckets: Mutex::new(HashMap::new()),
            inflight_dials: Mutex::new(HashMap::new()),
            dial_count: AtomicU64::new(0),
        }
    }

    fn ordered_endpoints(&self, endpoints: &[PublicDohEndpoint]) -> Vec<PublicDohEndpoint> {
        let now = Instant::now();
        let buckets = self.buckets.lock();
        let mut scored: Vec<(usize, u32, PublicDohEndpoint)> = endpoints
            .iter()
            .enumerate()
            .map(|(idx, &ep)| {
                let penalty = buckets
                    .get(&ep.ip)
                    .map(|b| {
                        // Decay failure penalty after 30 seconds so recovered endpoints are retried.
                        if b.last_failure.is_some_and(|t| {
                            now.saturating_duration_since(t) > Duration::from_secs(30)
                        }) {
                            0
                        } else {
                            b.consecutive_failures
                        }
                    })
                    .unwrap_or(0);
                (idx, penalty, ep)
            })
            .collect();
        scored.sort_by_key(|(idx, penalty, _)| (*penalty, *idx));
        scored.into_iter().map(|(_, _, ep)| ep).collect()
    }

    fn record_success(&self, ip: IpAddr) {
        let mut buckets = self.buckets.lock();
        let b = buckets.entry(ip).or_default();
        b.consecutive_failures = 0;
        b.last_failure = None;
    }

    fn record_failure(&self, ip: IpAddr) {
        let mut buckets = self.buckets.lock();
        let b = buckets.entry(ip).or_default();
        b.consecutive_failures = b.consecutive_failures.saturating_add(1);
        b.last_failure = Some(Instant::now());
    }

    fn take_pooled(&self, ip: IpAddr) -> Option<DohSender> {
        let mut buckets = self.buckets.lock();
        let bucket = buckets.get_mut(&ip)?;

        if let Some(h2) = &bucket.h2 {
            let expired = h2.last_used.lock().elapsed() >= DOH_H2_IDLE_TTL;
            if h2.sender.is_closed() || expired {
                bucket.h2 = None;
            } else {
                *h2.last_used.lock() = Instant::now();
                return Some(DohSender::H2(h2.clone()));
            }
        }

        while let Some(h1) = bucket.h1.pop() {
            if !h1.sender.is_closed() && h1.last_used.elapsed() < DOH_H1_IDLE_TTL {
                return Some(DohSender::H1(h1));
            }
        }
        None
    }

    fn evict_h2(&self, ip: IpAddr, broken: &Arc<PooledH2>) {
        let mut buckets = self.buckets.lock();
        if let Some(bucket) = buckets.get_mut(&ip) {
            if bucket
                .h2
                .as_ref()
                .is_some_and(|cur| Arc::ptr_eq(cur, broken))
            {
                bucket.h2 = None;
            }
        }
    }

    fn return_h1(&self, ip: IpAddr, mut h1: PooledH1) {
        if h1.sender.is_closed() {
            return;
        }
        h1.last_used = Instant::now();
        let mut buckets = self.buckets.lock();
        let bucket = buckets.entry(ip).or_default();
        bucket
            .h1
            .retain(|c| !c.sender.is_closed() && c.last_used.elapsed() < DOH_H1_IDLE_TTL);
        if bucket.h1.len() < 4 {
            bucket.h1.push(h1);
        }
    }

    async fn dial_fresh(&self, ep: PublicDohEndpoint, timeout: Duration) -> Option<DohSender> {
        self.dial_count.fetch_add(1, Ordering::Relaxed);
        let addr = SocketAddr::new(ep.ip, 443);
        let tcp = tokio::time::timeout(timeout, TcpStream::connect(addr))
            .await
            .ok()?
            .ok()?;
        let _ = tcp.set_nodelay(true);

        // Direct-IP TLS connection using IP SAN verification and the cached ClientConfig.
        let sni = ServerName::from(ep.ip);
        let connector = TlsConnector::from(ech_tls::doh_tls_config());
        let stream = tokio::time::timeout(timeout, connector.connect(sni, tcp))
            .await
            .ok()?
            .ok()?;

        let is_h2 = stream.get_ref().1.alpn_protocol() == Some(b"h2");
        if is_h2 {
            let mut builder = http2::Builder::new(TokioExecutor::new());
            builder
                .timer(TokioTimer::new())
                .keep_alive_interval(Some(DOH_H2_KEEPALIVE_INTERVAL))
                .keep_alive_timeout(DOH_H2_KEEPALIVE_TIMEOUT)
                .keep_alive_while_idle(true);
            let (sender, conn) =
                tokio::time::timeout(timeout, builder.handshake(TokioIo::new(stream)))
                    .await
                    .ok()?
                    .ok()?;
            tokio::spawn(async move {
                let _ = conn.await;
            });
            let pooled = Arc::new(PooledH2 {
                sender,
                last_used: Mutex::new(Instant::now()),
            });
            {
                let mut buckets = self.buckets.lock();
                buckets.entry(ep.ip).or_default().h2 = Some(pooled.clone());
            }
            Some(DohSender::H2(pooled))
        } else {
            let (sender, conn) =
                tokio::time::timeout(timeout, http1::handshake(TokioIo::new(stream)))
                    .await
                    .ok()?
                    .ok()?;
            tokio::spawn(async move {
                let _ = conn.await;
            });
            Some(DohSender::H1(PooledH1 {
                sender,
                last_used: Instant::now(),
            }))
        }
    }

    async fn acquire(&self, ep: PublicDohEndpoint, timeout: Duration) -> Option<DohSender> {
        if let Some(sender) = self.take_pooled(ep.ip) {
            return Some(sender);
        }

        enum Role {
            Leader(watch::Sender<Option<bool>>),
            Follower(watch::Receiver<Option<bool>>),
        }

        let role = {
            let mut inflight = self.inflight_dials.lock();
            if let Some(rx) = inflight.get(&ep.ip) {
                Role::Follower(rx.clone())
            } else {
                let (tx, rx) = watch::channel(None);
                inflight.insert(ep.ip, rx);
                Role::Leader(tx)
            }
        };

        match role {
            Role::Leader(tx) => {
                let guard = DialGuard {
                    pool: self,
                    ip: ep.ip,
                    tx: Some(tx),
                };
                let res = self.dial_fresh(ep, timeout).await;
                guard.finish(res.is_some());
                res
            }
            Role::Follower(mut rx) => {
                let deadline = Instant::now() + timeout;
                loop {
                    let current = *rx.borrow();
                    if let Some(ok) = current {
                        if ok {
                            if let Some(sender) = self.take_pooled(ep.ip) {
                                return Some(sender);
                            }
                            let rem = deadline.saturating_duration_since(Instant::now());
                            if rem.is_zero() {
                                return None;
                            }
                            return self.dial_fresh(ep, rem).await;
                        }
                        return None;
                    }
                    let rem = deadline.saturating_duration_since(Instant::now());
                    if rem.is_zero() {
                        return None;
                    }
                    match tokio::time::timeout(rem, rx.changed()).await {
                        Ok(Ok(())) => continue,
                        Ok(Err(_)) => {
                            let rem = deadline.saturating_duration_since(Instant::now());
                            if rem.is_zero() {
                                return None;
                            }
                            return self.dial_fresh(ep, rem).await;
                        }
                        Err(_) => return None,
                    }
                }
            }
        }
    }

    async fn send_query(
        &self,
        ep: PublicDohEndpoint,
        wire: Arc<Vec<u8>>,
        timeout: Duration,
    ) -> Option<Message> {
        let deadline = Instant::now() + timeout;
        for attempt in 0..2 {
            let rem = deadline.saturating_duration_since(Instant::now());
            if rem.is_zero() {
                break;
            }
            let sender = if attempt == 0 {
                self.acquire(ep, rem).await
            } else {
                self.dial_fresh(ep, rem).await
            };
            let Some(sender) = sender else {
                self.record_failure(ep.ip);
                return None;
            };

            let rem = deadline.saturating_duration_since(Instant::now());
            if rem.is_zero() {
                self.record_failure(ep.ip);
                return None;
            }

            match sender {
                DohSender::H2(h2) => {
                    let req = http::Request::builder()
                        .method(http::Method::POST)
                        .uri(format!("https://{}{}", ep.sni, ep.path))
                        .header(http::header::CONTENT_TYPE, "application/dns-message")
                        .header(http::header::ACCEPT, "application/dns-message")
                        .body(Full::new(Bytes::copy_from_slice(&wire)))
                        .ok()?;

                    let mut handle = h2.sender.clone();
                    if tokio::time::timeout(rem, handle.ready())
                        .await
                        .ok()
                        .and_then(|r| r.ok())
                        .is_none()
                    {
                        self.evict_h2(ep.ip, &h2);
                        continue;
                    }

                    let rem = deadline.saturating_duration_since(Instant::now());
                    let resp = match tokio::time::timeout(rem, handle.send_request(req)).await {
                        Ok(Ok(r)) => r,
                        _ => {
                            self.evict_h2(ep.ip, &h2);
                            continue;
                        }
                    };
                    *h2.last_used.lock() = Instant::now();
                    if !resp.status().is_success() {
                        self.record_failure(ep.ip);
                        return None;
                    }
                    let rem = deadline.saturating_duration_since(Instant::now());
                    let body = match tokio::time::timeout(rem, resp.into_body().collect()).await {
                        Ok(Ok(collected)) => collected.to_bytes(),
                        _ => {
                            self.evict_h2(ep.ip, &h2);
                            self.record_failure(ep.ip);
                            return None;
                        }
                    };
                    if let Ok(msg) = Message::from_vec(&body) {
                        self.record_success(ep.ip);
                        return Some(msg);
                    }
                    self.record_failure(ep.ip);
                    return None;
                }
                DohSender::H1(mut h1) => {
                    let req = http::Request::builder()
                        .method(http::Method::POST)
                        .uri(ep.path)
                        .header(http::header::HOST, ep.sni)
                        .header(http::header::CONTENT_TYPE, "application/dns-message")
                        .header(http::header::ACCEPT, "application/dns-message")
                        .header(http::header::CONNECTION, "keep-alive")
                        .body(Full::new(Bytes::copy_from_slice(&wire)))
                        .ok()?;

                    if tokio::time::timeout(rem, h1.sender.ready())
                        .await
                        .ok()
                        .and_then(|r| r.ok())
                        .is_none()
                    {
                        continue;
                    }

                    let rem = deadline.saturating_duration_since(Instant::now());
                    let resp = match tokio::time::timeout(rem, h1.sender.send_request(req)).await {
                        Ok(Ok(r)) => r,
                        _ => continue,
                    };
                    if !resp.status().is_success() {
                        self.record_failure(ep.ip);
                        return None;
                    }
                    let rem = deadline.saturating_duration_since(Instant::now());
                    let body = match tokio::time::timeout(rem, resp.into_body().collect()).await {
                        Ok(Ok(collected)) => collected.to_bytes(),
                        _ => {
                            self.record_failure(ep.ip);
                            return None;
                        }
                    };
                    self.return_h1(ep.ip, h1);
                    if let Ok(msg) = Message::from_vec(&body) {
                        self.record_success(ep.ip);
                        return Some(msg);
                    }
                    self.record_failure(ep.ip);
                    return None;
                }
            }
        }
        self.record_failure(ep.ip);
        None
    }
}

/// Core hedged query scheduler: queries `HEDGE_INITIAL_FANOUT` (2) endpoints first,
/// and starts subsequent waves of `HEDGE_WAVE_SIZE` endpoints only after `hedge_delay`
/// or when an in-flight endpoint completes without `Verdict::Accept`.
pub(crate) async fn hedged_query_with<F, Fut>(
    endpoints: Vec<PublicDohEndpoint>,
    accept: fn(&Message) -> Verdict,
    timeout: Duration,
    hedge_delay: Duration,
    query_fn: F,
) -> Option<Message>
where
    F: Fn(PublicDohEndpoint, Duration) -> Fut + Send + Sync + 'static,
    Fut: Future<Output = Option<Message>> + Send + 'static,
{
    let query_fn = Arc::new(query_fn);
    let deadline = Instant::now() + timeout;
    let mut set = JoinSet::new();
    let mut next_idx = 0usize;

    let spawn_wave = |set: &mut JoinSet<Option<Message>>,
                      next_idx: &mut usize,
                      count: usize,
                      endpoints: &[PublicDohEndpoint],
                      query_fn: &Arc<F>,
                      deadline: Instant| {
        let end = (*next_idx + count).min(endpoints.len());
        while *next_idx < end {
            let ep = endpoints[*next_idx];
            *next_idx += 1;
            let rem = deadline.saturating_duration_since(Instant::now());
            if rem.is_zero() {
                break;
            }
            let q = query_fn.clone();
            set.spawn(async move { q(ep, rem).await });
        }
    };

    // Wave 1: query 2 healthiest endpoints first.
    spawn_wave(
        &mut set,
        &mut next_idx,
        HEDGE_INITIAL_FANOUT,
        &endpoints,
        &query_fn,
        deadline,
    );

    let mut negatives = 0usize;
    let mut next_hedge_at = if next_idx < endpoints.len() {
        Some(Instant::now() + hedge_delay)
    } else {
        None
    };

    loop {
        let now = Instant::now();
        if now >= deadline {
            break;
        }
        if set.is_empty() {
            if next_idx >= endpoints.len() {
                break;
            }
            spawn_wave(
                &mut set,
                &mut next_idx,
                HEDGE_WAVE_SIZE,
                &endpoints,
                &query_fn,
                deadline,
            );
            next_hedge_at = if next_idx < endpoints.len() {
                Some(Instant::now() + hedge_delay)
            } else {
                None
            };
            continue;
        }

        let wait_until = match next_hedge_at {
            Some(h) if h < deadline => h,
            _ => deadline,
        };
        let wait_dur = wait_until.saturating_duration_since(now);

        match tokio::time::timeout(wait_dur, set.join_next()).await {
            Ok(Some(res)) => {
                if let Ok(Some(msg)) = res {
                    match accept(&msg) {
                        Verdict::Accept => {
                            set.abort_all();
                            return Some(msg);
                        }
                        Verdict::Negative => {
                            negatives += 1;
                            if negatives >= 3 {
                                set.abort_all();
                                return None;
                            }
                        }
                        Verdict::Reject => {}
                    }
                }
                // An in-flight endpoint failed or returned Reject/Negative; trigger next fallback wave immediately.
                if next_idx < endpoints.len() {
                    spawn_wave(
                        &mut set,
                        &mut next_idx,
                        HEDGE_WAVE_SIZE,
                        &endpoints,
                        &query_fn,
                        deadline,
                    );
                    next_hedge_at = if next_idx < endpoints.len() {
                        Some(Instant::now() + hedge_delay)
                    } else {
                        None
                    };
                }
            }
            Ok(None) => {
                if next_idx >= endpoints.len() {
                    break;
                }
            }
            Err(_) => {
                // Either hedge delay elapsed or overall deadline reached.
                if Instant::now() >= deadline {
                    break;
                }
                if next_idx < endpoints.len() {
                    spawn_wave(
                        &mut set,
                        &mut next_idx,
                        HEDGE_WAVE_SIZE,
                        &endpoints,
                        &query_fn,
                        deadline,
                    );
                    next_hedge_at = if next_idx < endpoints.len() {
                        Some(Instant::now() + hedge_delay)
                    } else {
                        None
                    };
                } else {
                    next_hedge_at = None;
                }
            }
        }
    }

    set.abort_all();
    None
}

pub async fn public_query(
    domain: &str,
    rtype: RecordType,
    accept: fn(&Message) -> Verdict,
    timeout: Duration,
) -> Option<Message> {
    let wire = Arc::new(encode_dns_query(domain, rtype).ok()?);
    let pool = doh_pool();
    let endpoints = pool.ordered_endpoints(PUBLIC_DOH_ENDPOINTS);
    hedged_query_with(endpoints, accept, timeout, HEDGE_DELAY, move |ep, rem| {
        let w = wire.clone();
        async move { doh_pool().send_query(ep, w, rem).await }
    })
    .await
}

pub fn accept_cf_ips(msg: &Message) -> Verdict {
    let ips = extract_ips(msg);
    if ips.is_empty() {
        return if matches!(
            msg.response_code(),
            ResponseCode::NoError | ResponseCode::NXDomain
        ) {
            Verdict::Negative
        } else {
            Verdict::Reject
        };
    }
    if cfnet::all_cloudflare(&ips) {
        Verdict::Accept
    } else {
        Verdict::Reject
    }
}

pub fn accept_any_ips(msg: &Message) -> Verdict {
    let ips = extract_ips(msg);
    if ips.is_empty() {
        return if matches!(
            msg.response_code(),
            ResponseCode::NoError | ResponseCode::NXDomain
        ) {
            Verdict::Negative
        } else {
            Verdict::Reject
        };
    }
    Verdict::Accept
}

pub fn accept_ech_https(msg: &Message) -> Verdict {
    if extract_ech_from_message(msg).is_some() {
        Verdict::Accept
    } else if matches!(
        msg.response_code(),
        ResponseCode::NoError | ResponseCode::NXDomain
    ) {
        Verdict::Negative
    } else {
        Verdict::Reject
    }
}

pub fn extract_ips(msg: &Message) -> Vec<IpAddr> {
    msg.answers()
        .iter()
        .filter_map(|rec| match rec.data() {
            Some(RData::A(a)) => Some(IpAddr::V4(a.0)),
            Some(RData::AAAA(aaaa)) => Some(IpAddr::V6(aaaa.0)),
            _ => None,
        })
        .collect()
}

pub fn extract_ech_from_message(msg: &Message) -> Option<Vec<u8>> {
    for rec in msg.answers() {
        if let Some(RData::HTTPS(https)) = rec.data() {
            for (key, value) in https.svc_params() {
                if *key == SvcParamKey::EchConfig {
                    if let SvcParamValue::EchConfig(ech) = value {
                        let bytes = ech_tls::ensure_ech_len_prefix(ech.0.clone());
                        if ech_tls::ech_key_usable(&bytes) {
                            return Some(bytes);
                        }
                    }
                }
            }
        }
    }
    None
}

pub async fn resolve_cf_domain(domain: &str, v4: bool, v6: bool) -> Vec<IpAddr> {
    let timeout = Duration::from_millis(2800);
    let mut out = Vec::new();
    match (v4, v6) {
        (true, true) => {
            let (m4, m6) = tokio::join!(
                public_query(domain, RecordType::A, accept_cf_ips, timeout),
                public_query(domain, RecordType::AAAA, accept_cf_ips, timeout),
            );
            if let Some(m) = m4 {
                for ip in extract_ips(&m) {
                    if !cfnet::is_skipped(ip) && !out.contains(&ip) {
                        out.push(ip);
                    }
                }
            }
            if let Some(m) = m6 {
                for ip in extract_ips(&m) {
                    if !out.contains(&ip) {
                        out.push(ip);
                    }
                }
            }
        }
        (true, false) => {
            if let Some(m) = public_query(domain, RecordType::A, accept_cf_ips, timeout).await {
                for ip in extract_ips(&m) {
                    if !cfnet::is_skipped(ip) && !out.contains(&ip) {
                        out.push(ip);
                    }
                }
            }
        }
        (false, true) => {
            if let Some(m) = public_query(domain, RecordType::AAAA, accept_cf_ips, timeout).await {
                for ip in extract_ips(&m) {
                    if !out.contains(&ip) {
                        out.push(ip);
                    }
                }
            }
        }
        (false, false) => {}
    }
    out
}

pub async fn fetch_ech_key(domain: &str) -> Option<Vec<u8>> {
    let msg = public_query(
        domain,
        RecordType::HTTPS,
        accept_ech_https,
        Duration::from_millis(2800),
    )
    .await?;
    extract_ech_from_message(&msg)
}

type QueryBackend = Arc<
    dyn Fn(String, RecordType, Duration) -> Pin<Box<dyn Future<Output = Option<Message>> + Send>>
        + Send
        + Sync,
>;

fn default_query_backend() -> QueryBackend {
    Arc::new(|host, rtype, timeout| {
        Box::pin(async move { public_query(&host, rtype, accept_any_ips, timeout).await })
    })
}

struct InflightGuard<'a> {
    inflight: &'a Mutex<HashMap<String, watch::Receiver<Option<Vec<IpAddr>>>>>,
    key: String,
    tx: Option<watch::Sender<Option<Vec<IpAddr>>>>,
}

impl<'a> InflightGuard<'a> {
    fn complete(mut self, ips: Vec<IpAddr>) {
        self.inflight.lock().remove(&self.key);
        if let Some(tx) = self.tx.take() {
            let _ = tx.send(Some(ips));
        }
    }
}

impl Drop for InflightGuard<'_> {
    fn drop(&mut self) {
        if self.tx.is_some() {
            // Leader was cancelled, timed out, or panicked before completing:
            // remove the in-flight entry and drop tx so followers wake up cleanly.
            self.inflight.lock().remove(&self.key);
            self.tx.take();
        }
    }
}

/// Cached resolver for non-covered external hosts (e.g. OAuth providers, external image links).
/// Coalesces concurrent cache misses per normalized lowercase hostname and filters out non-public IPs.
pub struct ExternalDnsCache {
    cache: RwLock<HashMap<String, (Vec<IpAddr>, Instant)>>,
    inflight: Mutex<HashMap<String, watch::Receiver<Option<Vec<IpAddr>>>>>,
    query_backend: QueryBackend,
    allow_system_fallback: bool,
}

impl ExternalDnsCache {
    pub fn new() -> Self {
        Self {
            cache: RwLock::new(HashMap::new()),
            inflight: Mutex::new(HashMap::new()),
            query_backend: default_query_backend(),
            allow_system_fallback: true,
        }
    }

    #[cfg(test)]
    pub(crate) fn with_backend(query_backend: QueryBackend, allow_system_fallback: bool) -> Self {
        Self {
            cache: RwLock::new(HashMap::new()),
            inflight: Mutex::new(HashMap::new()),
            query_backend,
            allow_system_fallback,
        }
    }

    fn get_cached(&self, key: &str) -> Option<Vec<IpAddr>> {
        let guard = self.cache.read();
        let (ips, at) = guard.get(key)?;
        if at.elapsed() < Duration::from_secs(300) && !ips.is_empty() {
            Some(ips.clone())
        } else {
            None
        }
    }

    pub async fn resolve(&self, host: &str) -> Vec<IpAddr> {
        let trimmed = host.trim().trim_matches(['[', ']']);
        if trimmed.is_empty() {
            return Vec::new();
        }
        if let Ok(ip) = trimmed.parse::<IpAddr>() {
            return if is_public_ip(ip) {
                vec![ip]
            } else {
                Vec::new()
            };
        }
        let key = trimmed.trim_end_matches('.').to_ascii_lowercase();
        if key.is_empty() {
            return Vec::new();
        }

        loop {
            if let Some(cached) = self.get_cached(&key) {
                return cached;
            }

            enum Role {
                Leader(watch::Sender<Option<Vec<IpAddr>>>),
                Follower(watch::Receiver<Option<Vec<IpAddr>>>),
            }

            let role = {
                let mut inflight = self.inflight.lock();
                // Double-check cache while holding inflight lock to avoid missed wakeups.
                if let Some(cached) = self.get_cached(&key) {
                    return cached;
                }
                if let Some(rx) = inflight.get(&key) {
                    Role::Follower(rx.clone())
                } else {
                    let (tx, rx) = watch::channel(None);
                    inflight.insert(key.clone(), rx);
                    Role::Leader(tx)
                }
            };

            match role {
                Role::Leader(tx) => {
                    let guard = InflightGuard {
                        inflight: &self.inflight,
                        key: key.clone(),
                        tx: Some(tx),
                    };
                    let ips = self.resolve_uncached(&key, trimmed).await;
                    if !ips.is_empty() {
                        let mut w = self.cache.write();
                        if w.len() > 256 {
                            w.clear();
                        }
                        w.insert(key.clone(), (ips.clone(), Instant::now()));
                    }
                    guard.complete(ips.clone());
                    return ips;
                }
                Role::Follower(mut rx) => {
                    loop {
                        let current = rx.borrow().clone();
                        if let Some(ips) = current {
                            return ips;
                        }
                        if rx.changed().await.is_err() {
                            // Leader was cancelled/panicked; retry loop to check cache or become leader.
                            break;
                        }
                    }
                }
            }
        }
    }

    async fn resolve_uncached(&self, key: &str, raw_host: &str) -> Vec<IpAddr> {
        let timeout = Duration::from_millis(2500);
        let q4 = (self.query_backend)(key.to_string(), RecordType::A, timeout);
        let q6 = (self.query_backend)(key.to_string(), RecordType::AAAA, timeout);
        let (m4, m6) = tokio::join!(q4, q6);

        let mut ips = Vec::new();
        if let Some(m) = m4 {
            for ip in extract_ips(&m) {
                if is_public_ip(ip) && !ips.contains(&ip) {
                    ips.push(ip);
                }
            }
        }
        if let Some(m) = m6 {
            for ip in extract_ips(&m) {
                if is_public_ip(ip) && !ips.contains(&ip) {
                    ips.push(ip);
                }
            }
        }
        if ips.is_empty() && self.allow_system_fallback {
            if let Ok(addrs) = tokio::net::lookup_host((raw_host, 443)).await {
                for sa in addrs {
                    let ip = sa.ip();
                    if is_public_ip(ip) && !ips.contains(&ip) {
                        ips.push(ip);
                    }
                }
            }
        }
        ips
    }
}

impl Default for ExternalDnsCache {
    fn default() -> Self {
        Self::new()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use hickory_proto::rr::Record;
    use std::sync::atomic::AtomicUsize;

    fn make_a_message(domain: &str, ip: Ipv4Addr) -> Message {
        let mut msg = Message::new();
        msg.set_response_code(ResponseCode::NoError);
        let name = Name::from_str(&format!("{domain}.")).unwrap();
        msg.add_answer(Record::from_rdata(name, 60, RData::A(ip.into())));
        msg
    }

    fn make_aaaa_message(domain: &str, ip: Ipv6Addr) -> Message {
        let mut msg = Message::new();
        msg.set_response_code(ResponseCode::NoError);
        let name = Name::from_str(&format!("{domain}.")).unwrap();
        msg.add_answer(Record::from_rdata(name, 60, RData::AAAA(ip.into())));
        msg
    }

    fn make_empty_message(code: ResponseCode) -> Message {
        let mut msg = Message::new();
        msg.set_response_code(code);
        msg
    }

    #[test]
    fn encode_dns_query_produces_valid_wire_message() {
        let wire = encode_dns_query("icook.tw", RecordType::HTTPS).unwrap();
        let parsed = Message::from_vec(&wire).unwrap();
        assert_eq!(parsed.queries().len(), 1);
        assert_eq!(parsed.queries()[0].query_type(), RecordType::HTTPS);
    }

    #[test]
    fn is_public_ip_filters_non_public_and_mapped_addresses() {
        // Public addresses allowed
        assert!(is_public_ip("1.1.1.1".parse().unwrap()));
        assert!(is_public_ip("8.8.8.8".parse().unwrap()));
        assert!(is_public_ip("104.16.132.229".parse().unwrap()));
        assert!(is_public_ip("2606:4700:4700::1111".parse().unwrap()));
        assert!(is_public_ip("::ffff:1.1.1.1".parse().unwrap()));

        // Non-public IPv4 rejected
        for addr in [
            "0.0.0.0",
            "0.1.2.3",
            "127.0.0.1",
            "127.255.255.254",
            "10.0.0.1",
            "172.16.0.1",
            "192.168.1.1",
            "169.254.169.254",
            "100.64.0.1",
            "192.0.2.1",
            "198.51.100.1",
            "203.0.113.1",
            "224.0.0.1",
            "240.0.0.1",
            "255.255.255.255",
        ] {
            let ip: IpAddr = addr.parse().unwrap();
            assert!(!is_public_ip(ip), "expected {addr} to be rejected");
        }

        // Non-public IPv6 & IPv4-mapped IPv6 rejected
        for addr in [
            "::",
            "::1",
            "::ffff:127.0.0.1",
            "::ffff:10.0.0.1",
            "::ffff:169.254.169.254",
            "::ffff:192.168.0.1",
            "fc00::1",
            "fd12:3456::1",
            "fe80::1",
            "ff02::1",
            "2001:db8::1",
            "64:ff9b::127.0.0.1",
        ] {
            let ip: IpAddr = addr.parse().unwrap();
            assert!(!is_public_ip(ip), "expected {addr} to be rejected");
        }
    }

    #[tokio::test]
    async fn external_dns_cache_rejects_non_public_ip_literals() {
        let cache = ExternalDnsCache::new();
        assert!(cache.resolve("127.0.0.1").await.is_empty());
        assert!(cache.resolve("[::1]").await.is_empty());
        assert!(cache.resolve("[::ffff:127.0.0.1]").await.is_empty());
        assert!(cache.resolve("10.0.0.1").await.is_empty());
        assert!(cache.resolve("169.254.169.254").await.is_empty());
        assert_eq!(
            cache.resolve("1.1.1.1").await,
            vec!["1.1.1.1".parse::<IpAddr>().unwrap()]
        );
    }

    #[tokio::test]
    async fn external_dns_cache_coalesces_concurrent_misses_and_filters_private_ips() {
        let a_calls = Arc::new(AtomicUsize::new(0));
        let aaaa_calls = Arc::new(AtomicUsize::new(0));
        let a_c = a_calls.clone();
        let aaaa_c = aaaa_calls.clone();

        let backend: QueryBackend = Arc::new(move |host, rtype, _timeout| {
            let a_c = a_c.clone();
            let aaaa_c = aaaa_c.clone();
            Box::pin(async move {
                tokio::time::sleep(Duration::from_millis(60)).await;
                match rtype {
                    RecordType::A => {
                        a_c.fetch_add(1, Ordering::SeqCst);
                        // Include one private IP and one public IP to verify filtering
                        let mut msg = make_a_message(&host, Ipv4Addr::new(10, 0, 0, 1));
                        let name = Name::from_str(&format!("{host}.")).unwrap();
                        msg.add_answer(Record::from_rdata(
                            name,
                            60,
                            RData::A(Ipv4Addr::new(93, 184, 216, 34).into()),
                        ));
                        Some(msg)
                    }
                    RecordType::AAAA => {
                        aaaa_c.fetch_add(1, Ordering::SeqCst);
                        Some(make_aaaa_message(
                            &host,
                            "2606:2800:220:1:248:1893:25c8:1946".parse().unwrap(),
                        ))
                    }
                    _ => None,
                }
            })
        });

        let cache = Arc::new(ExternalDnsCache::with_backend(backend, false));
        let mut tasks = JoinSet::new();
        for i in 0..10 {
            let c = cache.clone();
            // Mix uppercase/lowercase and trailing dot to test normalization
            let host = if i % 2 == 0 {
                "Example.COM"
            } else {
                "example.com."
            };
            tasks.spawn(async move { c.resolve(host).await });
        }

        let expected: Vec<IpAddr> = vec![
            "93.184.216.34".parse().unwrap(),
            "2606:2800:220:1:248:1893:25c8:1946".parse().unwrap(),
        ];
        while let Some(res) = tasks.join_next().await {
            assert_eq!(res.unwrap(), expected);
        }

        assert_eq!(
            a_calls.load(Ordering::SeqCst),
            1,
            "concurrent misses must coalesce into a single A query"
        );
        assert_eq!(
            aaaa_calls.load(Ordering::SeqCst),
            1,
            "concurrent misses must coalesce into a single AAAA query"
        );
    }

    #[tokio::test]
    async fn external_dns_cache_cleans_up_inflight_on_leader_cancellation() {
        let calls = Arc::new(AtomicUsize::new(0));
        let c_clone = calls.clone();
        let backend: QueryBackend = Arc::new(move |host, rtype, _timeout| {
            let c_clone = c_clone.clone();
            Box::pin(async move {
                let n = c_clone.fetch_add(1, Ordering::SeqCst);
                if n < 2 {
                    // First attempt stalls so the leader gets aborted
                    tokio::time::sleep(Duration::from_secs(5)).await;
                }
                match rtype {
                    RecordType::A => Some(make_a_message(&host, Ipv4Addr::new(93, 184, 216, 34))),
                    _ => None,
                }
            })
        });

        let cache = Arc::new(ExternalDnsCache::with_backend(backend, false));
        let c1 = cache.clone();
        let leader = tokio::spawn(async move { c1.resolve("cancel-test.example").await });
        tokio::time::sleep(Duration::from_millis(30)).await;
        leader.abort();
        let _ = leader.await;

        // Subsequent caller must not hang and should resolve cleanly
        let ips =
            tokio::time::timeout(Duration::from_secs(1), cache.resolve("cancel-test.example"))
                .await
                .expect("subsequent caller timed out after leader cancellation");
        assert_eq!(ips, vec!["93.184.216.34".parse::<IpAddr>().unwrap()]);
    }

    #[tokio::test]
    async fn hedged_query_uses_two_endpoints_when_healthy() {
        let invoked = Arc::new(AtomicUsize::new(0));
        let inv = invoked.clone();

        let res = hedged_query_with(
            PUBLIC_DOH_ENDPOINTS.to_vec(),
            accept_any_ips,
            Duration::from_secs(2),
            Duration::from_millis(150),
            move |_ep, _rem| {
                let inv = inv.clone();
                async move {
                    inv.fetch_add(1, Ordering::SeqCst);
                    tokio::time::sleep(Duration::from_millis(10)).await;
                    Some(make_a_message(
                        "example.com",
                        Ipv4Addr::new(93, 184, 216, 34),
                    ))
                }
            },
        )
        .await;

        assert!(res.is_some());
        assert_eq!(
            invoked.load(Ordering::SeqCst),
            2,
            "healthy primary endpoints should only trigger initial 2-endpoint wave"
        );
    }

    #[tokio::test]
    async fn hedged_query_falls_back_when_primaries_stall_or_reject() {
        let invoked = Arc::new(AtomicUsize::new(0));
        let inv = invoked.clone();

        let res = hedged_query_with(
            PUBLIC_DOH_ENDPOINTS.to_vec(),
            accept_cf_ips,
            Duration::from_secs(2),
            Duration::from_millis(60),
            move |ep, _rem| {
                let inv = inv.clone();
                async move {
                    inv.fetch_add(1, Ordering::SeqCst);
                    match ep.name {
                        // First endpoint stalls
                        "AliDNS-1" => {
                            tokio::time::sleep(Duration::from_secs(5)).await;
                            None
                        }
                        // Second endpoint returns poisoned (non-CF) IP -> Verdict::Reject
                        "AliDNS-2" => {
                            Some(make_a_message("example.com", Ipv4Addr::new(31, 13, 66, 35)))
                        }
                        // Fallback endpoint returns valid Cloudflare IP -> Verdict::Accept
                        "DNSPod-1" => Some(make_a_message(
                            "example.com",
                            Ipv4Addr::new(104, 16, 132, 229),
                        )),
                        _ => None,
                    }
                }
            },
        )
        .await;

        let msg = res.expect("hedged fallback should succeed when primaries stall or reject");
        assert_eq!(
            extract_ips(&msg),
            vec!["104.16.132.229".parse::<IpAddr>().unwrap()]
        );
        assert!(invoked.load(Ordering::SeqCst) >= 3);
    }

    #[tokio::test]
    async fn hedged_query_stops_early_after_three_negatives() {
        let invoked = Arc::new(AtomicUsize::new(0));
        let inv = invoked.clone();

        let res = hedged_query_with(
            PUBLIC_DOH_ENDPOINTS.to_vec(),
            accept_any_ips,
            Duration::from_secs(2),
            Duration::from_millis(50),
            move |_ep, _rem| {
                let inv = inv.clone();
                async move {
                    inv.fetch_add(1, Ordering::SeqCst);
                    Some(make_empty_message(ResponseCode::NXDomain))
                }
            },
        )
        .await;

        assert!(res.is_none());
        assert!(invoked.load(Ordering::SeqCst) <= 6);
    }
}
