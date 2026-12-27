# Capture, search and browser settings

## Changing settings

Switches and choices take effect immediately. Drag a font size slider to preview the size and release it to apply. Tap **Undo** after resetting Capture, Network timeouts, editing preferences or Tool navigation to restore the previous settings.

## Saving traffic

**Settings → Capture** controls which request and response bodies Gingersnap saves in History and Intruder results. Changes apply to future captures in the current project. They leave existing captures, downloads, browser delivery and editable drafts intact.

A size limit keeps the beginning of each oversized body. History marks partial captures. A partial compressed body may fail to decode. To resend an incomplete request, increase the limit or enable request body capture, then capture the request again.

**History → Filters** searches saved traffic across the project. Body search uses up to 8 MiB per body and decodes content when possible. Use `*` for any sequence of characters and `?` for a single character. Other characters are literal.

**Rules → Scope** defines the project’s targets. Enable scope separately in History filters and Intercept settings. Exclusions take priority. For example, include both `example.com` and `*.example.com` to match the base domain and its subdomains.

## Connections

**Settings → Proxy** defaults to the local address `127.0.0.1` and port `8080`. The built-in browser uses the local address and follows port changes automatically. Selecting `0.0.0.0` lets other devices connect on all IPv4 interfaces without authentication. Use the device’s network address and proxy port on the client. HTTPS inspection requires the client to trust the exported CA.

**Settings → Network timeouts** lets you change each timeout separately. Tap a value, enter seconds and select **Apply**. Changes apply to new requests. The connection timeout includes DNS resolution, TCP connection and TLS negotiation. The read timeout measures inactivity between reads. An active download can take longer than this timeout.

**Repeater** uses the destination settings for the host and port. The request line specifies the path, query and HTTP version. Gingersnap normalizes Host and Content-Length and asks before following redirects.

## Browser

**Browser settings** apply across tabs and projects. Reload an open page to use a changed user agent. Disabling the HTTP cache leaves cookies, site storage and service worker caches intact.

**Console** runs JavaScript in the selected tab and frame. Use `var` or assign a property on `window` to retain a value between commands in the same page. Top-level `let` and `const` declarations do not persist across commands. Autocomplete handles simple identifier paths and skips accessor chains and function calls. Tap a suggestion or press Tab on a hardware keyboard.

WebView does not reliably distinguish log, info and debug messages, so they share a filter. Commands and results remain visible when level filters are active. Console messages and command history are kept in memory with size limits. The console does not classify XHR or Fetch traffic or show CSS engine diagnostics.
