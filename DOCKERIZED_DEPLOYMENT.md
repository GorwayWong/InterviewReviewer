# InterReview Docker 部署指南

本文档覆盖两种场景：

| 场景 | 编译位置 | 命令 | 适合 |
|------|---------|------|------|
| **本地开发** | 本机 mvn / npm | `docker compose -f docker-compose.yml -f docker-compose.dev.yml up` | 日常调试，秒级重启 |
| **生产部署** | Docker 内多阶段构建 | `docker compose up -d --build` | VPS 上线，无需装 Java/Node |

两者共用同一个 `docker-compose.yml` 作为 base；本地开发通过 `docker-compose.dev.yml` 覆盖 backend 和 frontend 的构建方式。

## 架构总览

```text
公网用户
  -> https://your-domain.com
  -> 宿主机 nginx，负责 HTTPS 和公网入口
       -> 反向代理到 127.0.0.1:8081
            -> frontend 容器里的 nginx
                 -> /        前端静态文件
                 -> /api/    转发到 Docker 内网 backend:8080

Docker Compose
  -> frontend  nginx，托管 Vue dist，并转发 /api
  -> backend   Spring Boot
  -> postgres  PostgreSQL + pgvector
  -> redis     Redis
```

---

## 本地开发（快速模式）

本地编译打包，Docker 只负责运行。镜像不含编译工具，构建几乎秒完成。

### 文件说明

```text
backend/Dockerfile.dev    # 纯 JRE 镜像，不做编译
frontend/Dockerfile.dev   # 纯 nginx 镜像，不做 npm build
docker-compose.dev.yml    # override 文件，把本地编译产物挂载进容器
```

### 工作流程

#### 1. 首次准备

```bash
# 后端编译
cd backend && mvn -DskipTests package && cd ..

# 前端编译
cd frontend && npm install && npm run build && cd ..
```

#### 2. 启动

```bash
docker compose -f docker-compose.yml -f docker-compose.dev.yml up --build
```

首次需要拉取基础镜像（JRE + nginx），之后启动是秒级的。

#### 3. 代码改动后重启

只需重新编译变更的部分，然后重启对应容器：

```bash
# 后端改动
cd backend && mvn -DskipTests package && cd ..
docker compose -f docker-compose.yml -f docker-compose.dev.yml restart backend

# 前端改动
cd frontend && npm run build && cd ..
docker compose -f docker-compose.yml -f docker-compose.dev.yml restart frontend
```

#### 4. 访问

```text
http://localhost:8081
```

### 本地 .env 注意事项

本地 HTTP 环境要确保：

```env
JWT_COOKIE_SECURE=false
CORS_ALLOWED_ORIGIN_PATTERNS=http://localhost:*,http://127.0.0.1:*
```

`docker-compose.yml` 中这些变量已有合适的默认值，本地开发无需额外创建 `.env`。

### 原理

`.dockerignore` 排除了 `target/` 和 `dist/`，所以 `Dockerfile.dev` 不用 `COPY`，而是通过 `docker-compose.dev.yml` 的 `volumes` 把本地编译产物直接挂载进容器：

```yaml
# docker-compose.dev.yml
services:
  backend:
    build:
      context: ./backend
      dockerfile: Dockerfile.dev
    volumes:
      - ./backend/target/interreview-backend-0.0.1-SNAPSHOT.jar:/app/app.jar:ro

  frontend:
    build:
      context: ./frontend
      dockerfile: Dockerfile.dev
    volumes:
      - ./frontend/dist:/usr/share/nginx/html:ro
```

---

## 生产部署（全容器化）

Docker 内完成编译+打包+运行，VPS 不需要安装 Java、Maven、Node.js、npm。

### 文件说明

```text
backend/Dockerfile        # 多阶段构建：Maven 编译 -> JRE 运行
frontend/Dockerfile       # 多阶段构建：Node 编译 -> nginx 托管
docker-compose.yml        # base compose，包含所有服务和环境变量
```

### 后端 Dockerfile（多阶段构建）

```dockerfile
# syntax=docker/dockerfile:1.7

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN --mount=type=cache,id=interreview-maven,target=/root/.m2,sharing=locked \
    mvn -B -DskipTests dependency:go-offline
COPY src ./src
RUN --mount=type=cache,id=interreview-maven,target=/root/.m2,sharing=locked \
    mvn -B -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
```

### 前端 Dockerfile（多阶段构建）

```dockerfile
# syntax=docker/dockerfile:1.7

FROM node:22-alpine AS build
WORKDIR /app
COPY package*.json ./
RUN --mount=type=cache,id=interreview-npm,target=/root/.npm,sharing=locked \
    npm ci --no-audit --no-fund
COPY . .
RUN npm run build

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
```

### BuildKit 缓存说明

`--mount=type=cache` 使用 Docker BuildKit 构建缓存：

- 缓存保存在当前机器的 Docker builder 中，本机和 VPS 各自独立。
- 第一次构建慢（需下载所有依赖），后续构建只编译变更部分。
- `docker builder prune` 或 `docker system prune -a` 会清掉缓存，下次构建又会变慢。

如果 VPS 上遇到缓存挂载不可用：

```bash
DOCKER_BUILDKIT=1 docker compose up -d --build
```

### 推荐端口结构

只向宿主机本地暴露前端容器：

```yaml
frontend:
  ports:
    - "127.0.0.1:8081:80"
```

后端不暴露到宿主机端口，只在 Docker 内网被 frontend nginx 访问：

```yaml
backend:
  expose:
    - "8080"
```

### 前端容器 nginx 配置

`frontend/nginx.conf`，关键点是 `proxy_pass http://backend:8080/api/`，利用 Docker 内网服务名直接访问后端：

```nginx
server {
    listen 80;

    root /usr/share/nginx/html;
    index index.html;

    client_max_body_size 10m;

    location /api/ {
        proxy_pass http://backend:8080/api/;
        proxy_http_version 1.1;

        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;

        proxy_read_timeout 120s;
    }

    location /assets/ {
        try_files $uri =404;
        expires 1y;
        add_header Cache-Control "public, immutable";
    }

    location / {
        try_files $uri $uri/ /index.html;
        add_header Cache-Control "no-cache, must-revalidate";
    }
}
```

### 生产环境 `.env`

在 VPS 项目根目录创建 `.env`：

```env
DOMAIN=your-domain.com

POSTGRES_PASSWORD=replace-with-strong-password
JWT_SECRET=replace-with-at-least-32-random-characters

AUTH_VERIFICATION_MAIL_FROM=noreply@your-domain.com
SPRING_MAIL_HOST=smtp.example.com
SPRING_MAIL_PORT=587
SPRING_MAIL_USERNAME=noreply@your-domain.com
SPRING_MAIL_PASSWORD=your-smtp-password

DEEPSEEK_API_KEY=
DEEPSEEK_BASE_URL=https://api.deepseek.com
DEEPSEEK_MODEL=deepseek-v4-flash
DEEPSEEK_TEMPERATURE=0.2
DEEPSEEK_MAX_TOKENS=4096

EMBEDDING_ENABLED=false
EMBEDDING_API_KEY=
EMBEDDING_BASE_URL=https://api.siliconflow.cn/v1
EMBEDDING_MODEL=BAAI/bge-m3
EMBEDDING_TOP_K=5
EMBEDDING_MAX_DISTANCE=0.28

AI_HTTP_CONNECT_TIMEOUT=PT5S
AI_HTTP_READ_TIMEOUT=PT60S
AI_HTTP_MAX_ATTEMPTS=2
AI_HTTP_RETRY_BACKOFF=PT1S

ALIYUN_OSS_REGION=
ALIYUN_OSS_ENDPOINT=
ALIYUN_OSS_BUCKET=
ALIYUN_OSS_ACCESS_KEY_ID=
ALIYUN_OSS_ACCESS_KEY_SECRET=
ALIYUN_OSS_PUBLIC_BASE_URL=
```

注意：

- `.env` 不要提交到 Git。
- `JWT_SECRET` 生产环境必须换成强随机字符串。
- 注册验证码依赖 SMTP，不配置邮件会导致注册卡住。

### 宿主机 nginx 配置

宿主机 nginx 只需要做 HTTPS 和入口转发：

```nginx
server {
    listen 80;
    server_name your-domain.com;

    return 301 https://$host$request_uri;
}

server {
    listen 443 ssl http2;
    server_name your-domain.com;

    ssl_certificate /etc/letsencrypt/live/your-domain.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/your-domain.com/privkey.pem;

    client_max_body_size 10m;

    location / {
        proxy_pass http://127.0.0.1:8081;
        proxy_http_version 1.1;

        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;

        proxy_read_timeout 120s;
    }
}
```

请求路径：

```text
https://your-domain.com/upload
  -> 宿主机 nginx
  -> frontend 容器 nginx
  -> /usr/share/nginx/html/index.html

https://your-domain.com/api/auth/login
  -> 宿主机 nginx
  -> frontend 容器 nginx
  -> backend:8080/api/auth/login
```

---

## 首次部署步骤

### 1. 拉代码

```bash
git clone your-repo-url InterReview
cd InterReview
```

### 2. 准备配置

```bash
cp .env.example .env
```

编辑 `.env`，填入生产环境配置。

### 3. 启动全套容器

```bash
docker compose up -d --build
```

查看状态：

```bash
docker compose ps
```

查看日志：

```bash
docker compose logs -f backend
docker compose logs -f frontend
```

### 4. 配置宿主机 nginx

写入宿主机 nginx 配置后检查：

```bash
sudo nginx -t
sudo systemctl reload nginx
```

### 5. 配置 HTTPS

```bash
sudo certbot --nginx -d your-domain.com
```

### 6. 验证

```bash
curl https://your-domain.com/api/actuator/health
```

浏览器访问 `https://your-domain.com`。

---

## 更新发布流程

```bash
git pull
docker compose up -d --build
docker compose ps
```

查看日志确认启动正常：

```bash
docker compose logs -f backend
```

---

## 回滚

回到上一个提交再重建：

```bash
git log --oneline -5
git checkout <previous-commit>
docker compose up -d --build
```

如果后续接入镜像仓库，可以用 tag 方式回滚，不需要在 VPS 上重新构建：

```text
构建镜像 -> 打 tag -> 推送 registry -> VPS 拉指定 tag
```

---

## 方案对比

### 方案 A：宿主机 nginx 托管前端 dist

```text
宿主机 nginx
  -> /      /var/www/interreview
  -> /api/  127.0.0.1:8080

Docker: backend + postgres + redis
```

- 优点：nginx 链路简单，静态文件更新直观，少一个容器。
- 缺点：VPS 需要 Node/npm，前后端发布流程分离。

### 方案 B：全容器化（本文档方案）

```text
宿主机 nginx
  -> frontend 容器 nginx
       -> 静态文件
       -> /api/  backend:8080

Docker: frontend + backend + postgres + redis
```

- 优点：一条命令部署，VPS 不需要 Java/Node，环境一致。
- 缺点：多一层 nginx，每次前端变更需重建镜像。

---

## 一句话总结

本地开发用 `docker compose -f docker-compose.yml -f docker-compose.dev.yml up`，本机编译秒级重启；生产上线用 `docker compose up -d --build`，Docker 内完成全部编译打包。
