# BackendStack reverse proxy

This setup targets a dedicated Linux host with public IPv4, a current patched NGINX with HTTP/2 and TLS support (syntax requires 1.25.1+), Next.js and Express. NGINX is the first public hop.

```text
Browser over HTTPS
    NGINX :443
        /api and /api/*     Express 127.0.0.1:5000
        everything else     Next.js 127.0.0.1:3000
                                server-side catalog reads → Express
```

Only expose ports 80 and 443 for web traffic. Restrict management access separately. Check both IPv4 and IPv6 firewall rules. Publish an AAAA record only after adding and testing matching IPv6 listeners on every server block. Use a trusted host since other processes on the same machine can also connect over loopback.

If a CDN, load balancer or container network sits in front, review the addresses before deploying. This configuration treats the TCP peer as the client. An extra proxy would put unrelated visitors into the same bucket. Only accept real client addresses from explicitly trusted proxy ranges and prevent direct origin access. See [NGINX real IP configuration](https://nginx.org/en/docs/http/ngx_http_realip_module.html) and [Express proxy trust](https://expressjs.com/en/guide/behind-proxies.html).

## 1. Prepare both apps

Keep the existing database and signing secrets in your deployment environment. These are additional settings for the respective services. Replace every occurrence of `backendstack.example` with your verified hostname.

**Express** in `backendstack-server`

```dotenv
NODE_ENV=production
BEHIND_NGINX=true
PORT=5000
CLIENT_URL=https://backendstack.example
```

Run `node src/server.cjs` under your service manager. Proxy mode binds Express to 127.0.0.1 and trusts exactly one local hop. NGINX replaces forwarded addresses before Express reads them. The existing application authentication, authorization and webhook signature checks still apply.

**Next.js** in `backendstack-client`

```dotenv
BEHIND_NGINX=true
API_URL=http://127.0.0.1:5000/api
NEXT_PUBLIC_SITE_URL=https://backendstack.example
```

Provide these values at **build and runtime**. Run `npm run build`, then start the production service with `npm run start -- --hostname 127.0.0.1 --port 3000`. Browser calls use the same origin under `/api`. The private API URL is for server-side catalog reads. Proxy builds omit the Next.js API rewrite, which keeps the public API entry point in one place.

For ordinary local development leave `BEHIND_NGINX` unset or false in both apps and use the existing dev commands. Rebuild after changing modes.

## 2. Check and install NGINX

1. Point DNS at the host and provision a certificate for the chosen hostname. The sample uses the Let's Encrypt directory layout. DNS validation works before the HTTPS server starts. Configure automated renewal and a successful renewal hook to test and reload NGINX.
2. Back up the active configuration. Check that `/etc/nginx/conf.d/*.conf` is included once inside `http {}`. Resolve any existing default listeners on 80 and 443 before installing this dedicated-host configuration. Never commit private keys.
3. From `backendstack-server`, edit the hostname and paths in a deployment copy, then validate before reloading.

```sh
cp deploy/nginx/backendstack.conf ./backendstack.conf.staged
# Replace backendstack.example throughout the staged file and verify certificate paths.
grep -n 'backendstack.example' ./backendstack.conf.staged
# Continue only when the placeholder is gone.
sudo install -m 0644 ./backendstack.conf.staged /etc/nginx/conf.d/backendstack.conf
sudo nginx -t && sudo systemctl reload nginx
```

On a first installation with NGINX stopped, start it after validation. The sample sets a one-day HSTS lifetime. Keep HTTPS available during rollback. If validation fails, restore the previous file before any further reload. For an application rollback restore the matching builds and environment settings together and keep the private ports closed.

## 3. Verify the deployment

Run these checks from the host with your own hostname.

```sh
ss -ltn
curl -I http://backendstack.example/courses
curl -I https://backendstack.example/courses
curl -i https://backendstack.example/api/auth/me
curl -i http://127.0.0.1:3000/api/auth/me
```

Expect loopback listeners for 3000 and 5000, a 308 HTTPS redirect, a working course page, a 401 JSON response without a login cookie and a 404 for the direct Next.js API path. Confirm from outside that neither app port is reachable. Check sign-in, refresh, logout and the payment provider's test webhook before accepting real traffic.

## Limits and tuning

These are initial per-IP settings for one NGINX instance. Workers share counters. Each API request counts against the general API limit and any matching additional limit. Bursts permit short spikes without queueing. Excess requests receive JSON with HTTP 429 and a conservative 12-second retry hint. Application-generated errors pass through unchanged.

| Traffic | Sustained rate | Burst |
| --- | ---: | ---: |
| Next.js pages and other web requests | 20/s | 60 |
| Next.js static bundles | 80/s | 160 |
| All API requests including webhooks | 15/s | 40 |
| Login, registration and password changes combined | 6/min | 5 |
| Token refresh | 30/min | 10 |
| Feedback, gift cards and contact forms combined | 5/min | 3 |
| Interview and résumé requests combined | 20/min | 5 |
| Create and verify payment orders combined | 12/min | 5 |

The proxy caps active requests at 60 per IP. API bodies are limited to 100 KiB, matching the default Express JSON limit. Other requests allow 1 MiB. Keep webhook payload requirements and application parsers in sync when changing sizes.

Monitor `/var/log/nginx/backendstack.access.log` for rejection rates, response times and upstream errors. Access logs omit query strings, cookies and bodies. Restrict access to all logs and configure rotation, since paths and error logs can contain sensitive information. Review shared networks such as classrooms before tightening limits. IP limits complement account-level controls and upstream DDoS protection.

Edit rates in `limit_req_zone` and bursts in the corresponding `location`. When adding a sensitive API operation, update the method and path maps and the tests together. See [NGINX request limits](https://nginx.org/en/docs/http/ngx_http_limit_req_module.html), [connection limits](https://nginx.org/en/docs/http/ngx_http_limit_conn_module.html), [proxy headers](https://nginx.org/en/docs/http/ngx_http_proxy_module.html) and [Next.js self-hosting](https://nextjs.org/docs/app/guides/self-hosting).

## Repeatable local checks

Run from `backendstack-server` with Node 22+, project dependencies, NGINX and OpenSSL available. Set `NGINX_BIN` and `OPENSSL_BIN` to absolute executable paths if needed.

```sh
npm test
node --test deploy/nginx/proxy.test.cjs
```

The second command renders the production file with ephemeral loopback ports, generates a temporary test certificate, runs `nginx -t` and starts an isolated NGINX instance against two local test services. It checks routing, headers, cookies, raw webhook bytes, redirects, size limits, throttling and recovery. It uses no real accounts or payment requests.
