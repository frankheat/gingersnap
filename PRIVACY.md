# Privacy

Gingersnap stores projects locally, with no built-in analytics or automatic uploads to the developer. **URLs, headers and bodies in History can contain cookies, tokens and passwords.** Use a test account.

## What gets saved?

| Data | How to remove it |
| --- | --- |
| Captured requests and responses, including originals | Delete entries or use **Clear history** in **Tools → History**. **Settings → Capture** limits body storage for new entries only. |
| Saved requests, drafts, rules and notes | Delete the project. Clearing History leaves these intact. |
| Browser history, cookies, site storage and cache | Use **Browser settings → Delete browsing data**. This affects all projects. Open pages can store data again. |
| Bookmarks and downloads | Delete them separately. Projects share both. |
| HTTPS certificate | Remove the CA from Android’s trusted user credentials, even after uninstalling. Only the public certificate is exported. The private key stays in app-private storage. |

Android backup is disabled. Clearing app storage removes local projects and keys. Shared or exported copies may remain elsewhere.

## Network and access

- Files you select for upload are shared with the requesting page. If request body capture is enabled, uploaded content may also be saved in History.
- Sites see the IP address you connect from. Searches go to your selected provider (Google by default). Replaying a request can change server data.
- Gingersnap opts out of Android WebView metrics. The browser connects directly when the proxy is off. Other apps are not routed automatically.
- Render uses the captured or edited response. JavaScript and external resources are off by default. If you enable external resources, each preview can contact third parties through the proxy without adding requests to History or pausing in Intercept. These requests omit browser cookies and authorization headers, but URLs can contain sensitive data. With both options enabled, scripts can also initiate requests.
- HTTP traffic travels in cleartext. Android’s app-wide trust settings include system certificates and all user-installed CAs, even with the proxy off. Only install CAs you trust.
- The proxy has **no authentication**. By default, other apps on your device can reach `127.0.0.1:8080`. If you enable network access, anyone who can reach the proxy can use it.
- **Settings → App lock** restricts access to the interface. It does not encrypt the database or stop background tasks.

[Security](SECURITY.md) · [Back to Gingersnap](README.md)
