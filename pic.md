# InterReview 网络架构图

> Docker 化部署架构，假设部署到 VPS（IP 地址：`VPS_IP`）

```mermaid
flowchart TB
    subgraph 互联网["🌐 互联网"]
        USER["🖥️ 用户浏览器<br/>https://VPS_IP:443"]
        AUTH["📧 SMTP 邮件服务<br/>发送验证码"]
    end

    subgraph 第三方AI["🤖 第三方 AI 服务"]
        DEEPSEEK["DeepSeek API<br/>api.deepseek.com"]
        SILICON["SiliconFlow Embedding<br/>api.siliconflow.cn"]
    end

    subgraph VPS["🖥️ VPS 服务器 (VPS_IP)"]

        subgraph 反向代理["nginx 反向代理 (可选)<br/>:443 → :8081"]
            direction LR
            TLS["🔒 TLS 终止<br/>Let's Encrypt"]
        end

        subgraph DockerNet["🐳 Docker 虚拟网络 (bridge)"]

            subgraph FE["frontend 容器"]
                NGINX["nginx :80<br/>📦 静态文件 + /api 代理"]
            end

            subgraph BE["backend 容器"]
                SPRING["Spring Boot :8080<br/>⚙️ 业务逻辑"]
            end

            subgraph DB["postgres 容器"]
                PG[("PostgreSQL :5432<br/>🗄️ 主数据库<br/>+ pgvector 向量搜索")]
            end

            subgraph CACHE["redis 容器"]
                RD[("Redis :6379<br/>⚡ 缓存 / 限流 / 验证码<br/>+ Token 拒绝列表")]
            end

        end
    end

    subgraph STORAGE["☁️ 阿里云 OSS"]
        OSS["interreview-gorway<br/>📎 图片 / 文件存储"]
    end

    %% 用户到 VPS
    USER <-->|"HTTPS :443"| TLS
    TLS <-->|":8081"| NGINX

    %% nginx 路由
    NGINX -->|"/api/* → proxy_pass"| SPRING
    NGINX -->|"/* → 静态文件"| NGINX

    %% 后端到基础设施
    SPRING -->|"jdbc:postgresql://postgres:5432"| PG
    SPRING -->|"redis:6379"| RD

    %% 后端到外部服务
    SPRING -.->|"🔑 DeepSeek API Key<br/>抽题 / 语义合并"| DEEPSEEK
    SPRING -.->|"🔑 SiliconFlow API Key<br/>文本向量化"| SILICON
    SPRING -.->|"📧 注册验证码"| AUTH
    SPRING -.->|"☁️ 图片上传"| OSS

    %% 样式
    classDef container fill:#1b1b2f,stroke:#e94560,color:#eee
    classDef db fill:#16213e,stroke:#0f3460,color:#eee
    classDef external fill:#2d2d2d,stroke:#666,color:#999,stroke-dasharray: 5 5
    class FE,BE container
    class DB,CACHE db
    class AUTH,DEEPSEEK,SILICON,OSS,反向代理,TLS external
```

## 端口映射

```
宿主机                     Docker 内部
──────                     ──────────
VPS_IP:443  ──nginx──→   frontend:80
                         backend:8080     (只 expose，宿主机直连不到)
                         postgres:5432
                         redis:6379
```

## 各容器出站流量

| 容器 | 访问目标 | 协议 | 原因 |
|------|----------|------|------|
| frontend (nginx) | backend:8080 | HTTP | `/api` 反向代理 |
| backend | postgres:5432 | JDBC | 数据库 |
| backend | redis:6379 | Redis | 缓存 / 限流 / 验证码 |
| backend | api.deepseek.com:443 | HTTPS | AI 抽题 |
| backend | api.siliconflow.cn:443 | HTTPS | 文本向量化 |
| backend | SMTP 服务器:587 | SMTP | 邮件验证码 |
| backend | oss-cn-shenzhen.aliyuncs.com:443 | HTTPS | OSS 图片上传 |

> **注意**：frontend 容器不直接访问互联网——它只负责静态文件 + 反向代理。所有出站调用都来自 backend，因为它是唯一持有 API Key 和业务逻辑的地方。
