# Capture, search and browser settings

## Changing settings

Switches and choices take effect immediately. Drag a font size slider to preview the size and release it to apply. Tap **Undo** after resetting Capture, Network timeouts, editing preferences or Tool navigation to restore the previous settings.

## Navigating tools and messages

Swipe horizontally on **Tools** in the bottom bar or on supported areas of a tool. Use **Settings → Tool navigation → Swipe between tools** to turn this gesture on or off.

In a message editor with separate **Request** and **Response** tabs, swipe between them to compare both sides of the exchange.

## Editor

**Settings → Editor** lets you choose the syntax theme, font, weight and size. The defaults are **Petrol** and **DejaVu Sans Mono**. Select **GitHub** under **Syntax theme** to use the previous palette.

Changing JSON indentation updates existing **Pretty** views. It preserves manual edits and leaves the captured bytes unchanged.

### Render a response

Choose **View mode → Render** in History, Sitemap, Repeater, Intruder or Intercept to preview HTML, XHTML, SVG or a supported image. In Intercept, Render uses your current response draft without forwarding it. Switch back to **Pretty**, **Raw** or **Hex** to leave the preview. Pinch to zoom or long-press a link to copy it. Links and forms cannot navigate away.

Each preview starts fresh from the response body. It does not replay the original request or look up resources in History. **Settings → Editor → Response rendering** has two independent switches, both off by default.

- **Load external resources** allows additional GET requests while the proxy is running. Resources may have changed since capture. These requests skip History and Intercept. Render follows up to three redirects per resource on the same origin. Each preview allows up to 64 requests, including redirects, and up to 24 MiB each of transferred and decoded resource bodies. Closing the preview cancels pending requests.
- **JavaScript** allows scripts to run in the preview. With external resources off, only inline scripts can run.

## Saving traffic

**Settings → Capture** controls which request and response bodies Gingersnap saves in History and Intruder results. Changes apply to future captures in the current project. They leave existing captures, downloads, browser delivery and editable drafts intact.

A size limit keeps the beginning of each oversized body. History marks partial captures. A partial compressed body may fail to decode. To resend an incomplete request, increase the limit or enable request body capture, then capture the request again.

**History → Filters** updates the list as you choose filters. Finish entering extensions with the plus button, the keyboard action or by leaving the field. **Clear filters** keeps the search text and sort order. Tap **Undo** to restore the previous filters. Body search uses up to 8 MiB per body and decodes content when possible. Use `*` for any sequence of characters and `?` for a single character. Other characters are literal.

**Rules → Scope** defines the project’s targets. Adding or editing a target updates the project immediately after confirmation. Removing the last included target brings all non-excluded hosts into scope. Enable scope separately in History filters and Intercept settings. Use **Apply** to enable a complete set of interception filters. Exclusions take priority. For example, include both `example.com` and `*.example.com` to match the base domain and its subdomains.

**Intruder** saves changes to the current session’s settings and extractor list automatically. Preprocessors edited inside a payload stay in its draft until you save the payload.

## Connections

**Settings → Proxy** defaults to the local address `127.0.0.1` and port `8080`. The built-in browser uses the local address and follows port changes automatically. Selecting `0.0.0.0` lets other devices connect on all IPv4 interfaces without authentication. Use the device’s network address and proxy port on the client. HTTPS inspection requires the client to trust the exported CA.

**Settings → Network timeouts** lets you change each timeout separately. Tap a value, enter seconds and select **Apply**. Changes apply to new requests. The connection timeout includes DNS resolution, TCP connection and TLS negotiation. The read timeout measures inactivity between reads. An active download can take longer than this timeout.

**Repeater** uses the destination settings for the host and port. The request line specifies the path, query and HTTP version. Gingersnap normalizes Host and Content-Length and asks before following redirects.

## Browser

When a page asks for a file, choose it in Android’s file picker. If the page allows multiple files, you can select them together.

In **Storage**, swipe between **Local storage**, **Session storage** and **Cookies**. Large web storage values open in numbered parts.

**Browser settings** apply across tabs and projects. Reload an open page to use a changed user agent. Disabling the HTTP cache leaves cookies, site storage and service worker caches intact.

**Console** remembers the selected message levels across sessions. It runs JavaScript in the selected tab and frame. Use `var` or assign a property on `window` to retain a value between commands in the same page. Top-level `let` and `const` declarations do not persist across commands. Autocomplete handles simple identifier paths and skips accessor chains and function calls. Tap a suggestion or press Tab on a hardware keyboard.

WebView does not reliably distinguish log, info and debug messages, so they share a filter. Commands and results remain visible when level filters are active. Console messages and command history are kept in memory with size limits. The console does not classify XHR or Fetch traffic or show CSS engine diagnostics.
