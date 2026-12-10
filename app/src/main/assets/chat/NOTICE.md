# Web chat renderer

The files under `vendor/` and extracted cosmetic DOM functions are from
https://github.com/kourou25/jinhuan at a36cd6f197a3c8507e84296b80a4aa8b19a4f564,
under the MIT license (vendor/LICENSE). `vendor/sources.json` records source hashes.
Only ES module import paths are rewritten for bundled loading. The app.js cosmetic
declarations are extracted by tools/web-chat/vendor.mjs rather than reimplemented
for individual skins. Styles not included in the public source snapshot and image
assets are loaded from their original site paths using the app's network stack.

The host adapter (runtime.js, renderer.js, index.html) owns message data, actions,
scrolling and account lifecycle. Community CSS/image styles continue to load from
the site's catalog and versioned endpoints. This renderer never starts another
message poller and does not send messages or acknowledge reads itself.
