# BackendStack NGINX Reverse Proxy

Dedicated-host NGINX reverse proxy setup routing public HTTPS traffic (`:443`) to Next.js (`127.0.0.1:3000`) and the Java Spring Boot API (`127.0.0.1:5000`).

## Architecture

```text
Browser over HTTPS
    NGINX :443
        /api and /api/*     Java Spring Boot 127.0.0.1:5000
        everything else     Next.js 127.0.0.1:3000
                                server-side catalog reads -> Spring Boot 127.0.0.1:5000
```

## Production Setup

1. **Java Spring Boot (`backendstack-server-java`)**:
   ```dotenv
   NODE_ENV=production
   BEHIND_NGINX=true
   FORWARD_HEADERS_STRATEGY=native
   PORT=5000
   SERVER_ADDRESS=127.0.0.1
   CLIENT_URL=https://backendstack.example
   ```
   Build and run:
   ```bash
   mvn clean package
   java -jar target/backendstack-server-java-1.0.0.jar
   ```

2. **Next.js (`backendstack-client`)**:
   ```dotenv
   BEHIND_NGINX=true
   API_URL=http://127.0.0.1:5000/api
   NEXT_PUBLIC_SITE_URL=https://backendstack.example
   ```

3. **NGINX**:
   Replace `backendstack.example` in `backendstack.conf` with your verified hostname and TLS certificate paths, then validate and reload NGINX:
   ```sh
   sudo install -m 0644 backendstack.conf /etc/nginx/conf.d/backendstack.conf
   sudo nginx -t && sudo systemctl reload nginx
   ```
