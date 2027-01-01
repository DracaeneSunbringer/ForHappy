//! Local dual-mode gateway listening on 127.0.0.1:0:
//! - Gateway HTTP mode (from OkHttp): plain loopback HTTP authenticated by a per-session
//!   `X-ForHappy-Gateway-Token`, restricted to covered hosts on port 443, and forwarded via
//!   UpstreamPool (TLS+ECH+H2).
//! - HTTP CONNECT tunnel mode (from Android WebView ProxyController): restricted to port 443
//!   and globally routable public IPs validated before upgrading connections.

use crate::doh;
use crate::edge_pin;
use crate::pool::{PoolBody, UpstreamPool};
use bytes::Bytes;
use http_body_util::{BodyExt, Empty, Full};
use hyper::body::Incoming;
use hyper::server::conn::http1;
use hyper::service::service_fn;
use hyper::{Method, Request, Response, StatusCode};
use hyper_util::rt::TokioIo;
use std::net::{IpAddr, SocketAddr, TcpListener as StdTcpListener};
use std::sync::Arc;
use std::time::Duration;
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::oneshot;

pub const GATEWAY_TOKEN_HEADER: &str = "x-forhappy-gateway-token";

pub struct GatewayHandle {
    pub port: u16,
    shutdown_tx: Option<oneshot::Sender<()>>,
}

impl GatewayHandle {
    pub fn stop(&mut self) {
        if let Some(tx) = self.shutdown_tx.take() {
            let _ = tx.send(());
        }
    }
}

pub fn spawn_gateway(
    pool: Arc<UpstreamPool>,
    gateway_token: String,
) -> Result<GatewayHandle, String> {
    if gateway_token.is_empty() {
        return Err("gateway token must not be empty".to_string());
    }
    let std_listener =
        StdTcpListener::bind("127.0.0.1:0").map_err(|e| format!("bind loopback failed: {e}"))?;
    std_listener
        .set_nonblocking(true)
        .map_err(|e| format!("set_nonblocking failed: {e}"))?;
    let port = std_listener
        .local_addr()
        .map_err(|e| format!("local_addr failed: {e}"))?
        .port();
    let listener =
        TcpListener::from_std(std_listener).map_err(|e| format!("tokio listener failed: {e}"))?;

    let token = Arc::new(gateway_token);
    let (tx, mut rx) = oneshot::channel();
    tokio::spawn(async move {
        loop {
            tokio::select! {
                _ = &mut rx => break,
                accepted = listener.accept() => {
                    let Ok((stream, _)) = accepted else { break; };
                    let _ = stream.set_nodelay(true);
                    let pool = pool.clone();
                    let token = token.clone();
                    tokio::spawn(async move {
                        let io = TokioIo::new(stream);
                        let svc = service_fn(move |req| {
                            let pool = pool.clone();
                            let token = token.clone();
                            async move { handle_request(pool, token, req).await }
                        });
                        let _ = http1::Builder::new()
                            .preserve_header_case(true)
                            .serve_connection(io, svc)
                            .with_upgrades()
                            .await;
                    });
                }
            }
        }
    });

    Ok(GatewayHandle {
        port,
        shutdown_tx: Some(tx),
    })
}

fn verify_gateway_token(headers: &http::HeaderMap, expected: &str) -> bool {
    if expected.is_empty() {
        return false;
    }
    let mut values = headers.get_all(GATEWAY_TOKEN_HEADER).iter();
    let Some(provided) = values.next() else {
        return false;
    };
    if values.next().is_some() {
        return false;
    }
    aws_lc_rs::constant_time::verify_slices_are_equal(provided.as_bytes(), expected.as_bytes())
        .is_ok()
}

fn forbidden_response(msg: &'static str) -> Response<PoolBody> {
    let body = Full::new(Bytes::from_static(msg.as_bytes()))
        .map_err(|never| match never {})
        .boxed();
    Response::builder()
        .status(StatusCode::FORBIDDEN)
        .header(http::header::CONTENT_TYPE, "text/plain; charset=utf-8")
        .body(body)
        .unwrap()
}

async fn handle_request(
    pool: Arc<UpstreamPool>,
    gateway_token: Arc<String>,
    req: Request<Incoming>,
) -> Result<Response<PoolBody>, hyper::Error> {
    if req.method() == Method::CONNECT {
        return Ok(handle_connect(pool, req).await);
    }

    if !verify_gateway_token(req.headers(), &gateway_token) {
        return Ok(forbidden_response("forbidden: invalid gateway token"));
    }

    let Some(target_host) = req
        .headers()
        .get("x-forhappy-target-host")
        .and_then(|v| v.to_str().ok())
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .or_else(|| {
            req.headers()
                .get(http::header::HOST)
                .and_then(|v| v.to_str().ok())
                .map(|s| s.split(':').next().unwrap_or(s).trim().to_string())
                .filter(|s| !s.is_empty())
        })
    else {
        return Ok(forbidden_response("forbidden: missing target host"));
    };

    let target_port = match req.headers().get("x-forhappy-target-port") {
        Some(val) => match val.to_str().ok().and_then(|s| s.trim().parse::<u16>().ok()) {
            Some(p) => p,
            None => return Ok(forbidden_response("forbidden: invalid target port")),
        },
        None => 443,
    };

    if !edge_pin::is_covered_host(&target_host) || target_port != 443 {
        return Ok(forbidden_response("forbidden: disallowed target"));
    }

    let (mut parts, incoming) = req.into_parts();
    parts.headers.remove(GATEWAY_TOKEN_HEADER);
    let pool_req = Request::from_parts(parts, incoming.boxed());

    match pool.forward_http(&target_host, target_port, pool_req).await {
        Ok(resp) => {
            let (rparts, rbody) = resp.into_parts();
            Ok(Response::from_parts(rparts, rbody.boxed()))
        }
        Err(err) => {
            let body = Full::new(Bytes::from(err))
                .map_err(|never| match never {})
                .boxed();
            Ok(Response::builder()
                .status(StatusCode::BAD_GATEWAY)
                .header(http::header::CONTENT_TYPE, "text/plain; charset=utf-8")
                .body(body)
                .unwrap())
        }
    }
}

async fn handle_connect(pool: Arc<UpstreamPool>, req: Request<Incoming>) -> Response<PoolBody> {
    let authority = req
        .uri()
        .authority()
        .map(|a| a.to_string())
        .unwrap_or_default();
    let Some((host, port)) = parse_host_port(&authority) else {
        return forbidden_response("forbidden: invalid CONNECT authority");
    };

    if host.is_empty() || port != 443 {
        return forbidden_response("forbidden: disallowed CONNECT port");
    }

    // Reject raw non-public IP literals immediately before DNS resolution or upgrade.
    let trimmed_host = host.trim_matches(['[', ']']);
    if let Ok(ip) = trimmed_host.parse::<IpAddr>() {
        if !doh::is_public_ip(ip) {
            return forbidden_response("forbidden: non-public CONNECT target");
        }
    }

    // Resolve and filter destination IPs BEFORE returning 200 OK.
    let ips: Vec<IpAddr> = pool
        .resolve_connect_ips(&host)
        .await
        .into_iter()
        .filter(|ip| doh::is_public_ip(*ip))
        .collect();
    if ips.is_empty() {
        return forbidden_response("forbidden: no public destination IP");
    }

    let covered = edge_pin::is_covered_host(&host);
    tokio::spawn(async move {
        let Ok(upgraded) = hyper::upgrade::on(req).await else {
            return;
        };
        let mut upstream = None;
        for ip in ips {
            let addr = SocketAddr::new(ip, port);
            if let Ok(Ok(stream)) =
                tokio::time::timeout(Duration::from_secs(4), TcpStream::connect(addr)).await
            {
                let _ = stream.set_nodelay(true);
                upstream = Some(stream);
                break;
            } else if covered {
                // Only count failures for direct covered-host tunnels if TCP failed.
            }
        }
        let Some(mut upstream_tcp) = upstream else {
            return;
        };
        let mut client_io = TokioIo::new(upgraded);
        let _ = tokio::io::copy_bidirectional(&mut client_io, &mut upstream_tcp).await;
    });

    Response::builder()
        .status(StatusCode::OK)
        .body(Empty::<Bytes>::new().map_err(|n| match n {}).boxed())
        .unwrap()
}

fn parse_host_port(authority: &str) -> Option<(String, u16)> {
    let authority = authority.trim();
    if authority.is_empty() {
        return None;
    }
    if let Some(rest) = authority.strip_prefix('[') {
        let (host, tail) = rest.split_once(']')?;
        if host.is_empty() {
            return None;
        }
        if tail.is_empty() {
            return Some((host.to_string(), 443));
        }
        let port = tail.strip_prefix(':')?.parse::<u16>().ok()?;
        return Some((host.to_string(), port));
    }
    if let Some((host, port_str)) = authority.rsplit_once(':') {
        if host.is_empty() {
            return None;
        }
        let port = port_str.parse::<u16>().ok()?;
        return Some((host.to_string(), port));
    }
    Some((authority.to_string(), 443))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::doh::ExternalDnsCache;
    use crate::edge_pin::EdgePin;
    use crate::selector::{EdgeSelector, Ipv6Mode};
    use std::sync::atomic::{AtomicBool, Ordering};
    use tokio::io::{AsyncReadExt, AsyncWriteExt};

    async fn spawn_test_gateway(token: &str) -> GatewayHandle {
        let edge_pin = EdgePin::new();
        let external_dns = Arc::new(ExternalDnsCache::new());
        let selector = EdgeSelector::new(
            edge_pin.clone(),
            None,
            Vec::new(),
            Ipv6Mode::PreferV4,
            false,
            None,
        );
        let pool = UpstreamPool::new(edge_pin, selector, external_dns);
        spawn_gateway(pool, token.to_string()).expect("spawn_gateway failed")
    }

    async fn send_raw_request(port: u16, raw: &str) -> String {
        let mut stream = TcpStream::connect(("127.0.0.1", port)).await.unwrap();
        stream.write_all(raw.as_bytes()).await.unwrap();
        let mut buf = vec![0u8; 4096];
        let n = tokio::time::timeout(Duration::from_secs(2), stream.read(&mut buf))
            .await
            .expect("timed out reading gateway response")
            .unwrap();
        String::from_utf8_lossy(&buf[..n]).to_string()
    }

    #[tokio::test]
    async fn plain_http_requires_valid_token_covered_host_and_port_443() {
        let token = "test-secret-token-1234567890";
        let mut gw = spawn_test_gateway(token).await;

        // 1. Missing token -> 403 Forbidden
        let resp = send_raw_request(
            gw.port,
            "GET / HTTP/1.1\r\nHost: 52dmeme.com\r\nX-ForHappy-Target-Host: 52dmeme.com\r\nX-ForHappy-Target-Port: 443\r\n\r\n",
        )
        .await;
        assert!(
            resp.starts_with("HTTP/1.1 403 Forbidden"),
            "expected 403 for missing token, got: {resp}"
        );

        // 2. Wrong token -> 403 Forbidden
        let resp = send_raw_request(
            gw.port,
            "GET / HTTP/1.1\r\nHost: 52dmeme.com\r\nX-ForHappy-Target-Host: 52dmeme.com\r\nX-ForHappy-Target-Port: 443\r\nX-ForHappy-Gateway-Token: wrong-token\r\n\r\n",
        )
        .await;
        assert!(
            resp.starts_with("HTTP/1.1 403 Forbidden"),
            "expected 403 for wrong token, got: {resp}"
        );

        // 3. Valid token but non-covered host -> 403 Forbidden
        let resp = send_raw_request(
            gw.port,
            &format!(
                "GET / HTTP/1.1\r\nHost: example.com\r\nX-ForHappy-Target-Host: 127.0.0.1\r\nX-ForHappy-Target-Port: 443\r\nX-ForHappy-Gateway-Token: {token}\r\n\r\n"
            ),
        )
        .await;
        assert!(
            resp.starts_with("HTTP/1.1 403 Forbidden"),
            "expected 403 for non-covered host, got: {resp}"
        );

        // 4. Valid token and covered host, but non-443 port -> 403 Forbidden
        let resp = send_raw_request(
            gw.port,
            &format!(
                "GET / HTTP/1.1\r\nHost: 52dmeme.com\r\nX-ForHappy-Target-Host: 52dmeme.com\r\nX-ForHappy-Target-Port: 80\r\nX-ForHappy-Gateway-Token: {token}\r\n\r\n"
            ),
        )
        .await;
        assert!(
            resp.starts_with("HTTP/1.1 403 Forbidden"),
            "expected 403 for non-443 port, got: {resp}"
        );

        gw.stop();
    }

    #[tokio::test]
    async fn connect_blocks_loopback_canary_and_non_public_targets() {
        let mut gw = spawn_test_gateway("secret-token").await;

        // Start a local canary listener on loopback to reproduce the SSRF proof harness.
        let canary = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let canary_port = canary.local_addr().unwrap().port();
        let canary_hit = Arc::new(AtomicBool::new(false));
        let canary_hit_clone = canary_hit.clone();
        let canary_task = tokio::spawn(async move {
            if let Ok((mut sock, _)) = canary.accept().await {
                canary_hit_clone.store(true, Ordering::SeqCst);
                let _ = sock.write_all(b"CANARY_PONG_LOCAL_SERVICE\n").await;
            }
        });

        // Proof harness check: CONNECT to local canary port must return 403 and never reach canary.
        let req = format!(
            "CONNECT 127.0.0.1:{canary_port} HTTP/1.1\r\nHost: 127.0.0.1:{canary_port}\r\n\r\n"
        );
        let resp = send_raw_request(gw.port, &req).await;
        assert!(
            resp.starts_with("HTTP/1.1 403 Forbidden"),
            "expected 403 for loopback canary CONNECT, got: {resp}"
        );
        assert!(
            !resp.contains("CANARY_PONG_LOCAL_SERVICE"),
            "canary reply must not be received"
        );
        assert!(
            !canary_hit.load(Ordering::SeqCst),
            "canary listener must not be contacted"
        );

        // Non-public targets on port 443 and non-443 ports must all return 403 Forbidden.
        let disallowed_authorities = [
            "127.0.0.1:443",
            "[::1]:443",
            "[::ffff:127.0.0.1]:443",
            "10.0.0.1:443",
            "169.254.169.254:443",
            "192.168.1.1:443",
            "1.1.1.1:80",
            "1.1.1.1:8080",
            "example.com:80",
            "example.com:22",
        ];
        for authority in disallowed_authorities {
            let req = format!("CONNECT {authority} HTTP/1.1\r\nHost: {authority}\r\n\r\n");
            let resp = send_raw_request(gw.port, &req).await;
            assert!(
                resp.starts_with("HTTP/1.1 403 Forbidden"),
                "expected 403 for CONNECT {authority}, got: {resp}"
            );
        }

        canary_task.abort();
        gw.stop();
    }
}
