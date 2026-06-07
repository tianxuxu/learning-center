# learn-agent 阿里云最简化、最低成本部署方案

> 适用对象：learn-agent —— 一个 AI 个性化学习平台 MVP（单用户、无登录、轻量）。
>
> 本文档目标：**最简化部署 + 最低成本**。优先给出「一台服务器跑全部」的最省方案，并提供后续演进路径。
>
> ⚠️ **价格声明**：文中所有费用均为**估算**，仅用于量级参考，**以阿里云官网实时价格为准**。促销期、地域、规格、付费方式都会显著影响实际价格。

---

## 0. 技术栈速览（部署相关）

| 组件 | 技术 | 部署形态 |
| --- | --- | --- |
| 后端 | Java 21 + Spring Boot 3.x | 单一可执行 jar，内置 H2（本地文件），监听 `8080`，提供 REST + SSE |
| 前端 | React 18 + Vite + TS | 构建产物 `dist/`（纯静态文件） |
| LLM | OpenAI 兼容接口 | 外部 API（base-url / api-key / model 可配置），推荐阿里云百炼（DashScope）/ 通义千问 |
| 数据 | H2 文件 | MVP 阶段无独立 DB 服务器，落在服务器本地磁盘 |

**部署拓扑（最省方案 A）**：

```
用户浏览器
   │  HTTPS(443) / HTTP(80)
   ▼
[ 轻量应用服务器 ]
   Nginx  ──(静态)──►  /var/www/learn-agent  (前端 dist)
     │
     └─(反向代理 /api，关闭 buffering 支持 SSE)──► 127.0.0.1:8080 (Spring Boot jar, systemd 守护)
                                                        │
                                                        └─► H2 本地文件 /opt/learn-agent/data/*.mv.db
                                                        └─► 外部 LLM API (百炼/OpenAI 兼容)
```

---

## 1. 核心结论（TL;DR）

- **最省方案（推荐 MVP 采用）**：买**一台阿里云轻量应用服务器（Simple Application Server）2核2G**，在同一台机器上用 **Nginx 托管前端静态文件 + 反向代理后端 jar（systemd 守护）+ H2 本地文件**。
- **预估月成本量级**：**约 ¥60–90/月**（轻量服务器按年付折算后常见区间；新用户/促销可更低）。LLM 调用按量另计，可控。
- 一句话：**单台轻量应用服务器 + Nginx + systemd 跑 jar，是 MVP 阶段成本最低、最简单的可行方案。**

---

## 2. 方案梯度对比

> 月成本均为**估算**，未含 LLM token 费用与域名年费（域名约 ¥30–100/年，单独计）。

| 维度 | **方案A 极简最省（推荐 MVP）** | **方案B 标准** | **方案C 演进（V2，非 MVP）** |
| --- | --- | --- | --- |
| 定位 | 个人/MVP 验证 | 正式对外、需 HTTPS+域名 | 多用户、生产级、可扩展 |
| 计算 | 轻量应用服务器 2核2G | ECS 共享型 2核2G/4G | ECS（多台/弹性）或容器 ACK/SAE |
| 前端托管 | Nginx 本机静态目录 | OSS 静态网站 | OSS + CDN 全球加速 |
| 后端 | jar + systemd（本机） | jar + systemd（ECS） | 容器化 / 函数计算 FC |
| 数据库 | H2 本地文件 | H2 本地文件 或 轻量 RDS | RDS MySQL 高可用 |
| 负载均衡 | 无（单机 Nginx） | 无 或 轻量 | SLB/ALB |
| 域名/HTTPS | 可选（IP 直连即可调试） | 域名 + 免费 SSL + ICP 备案 | 域名 + SSL + WAF |
| **预估月成本** | **¥60–90** | **¥100–160**（含 OSS 少量+证书免费） | **¥400+（按规模上升）** |
| 优点 | 最便宜、最少组件、5 步上线 | 前后端解耦、静态分发更稳、专业域名 | 高可用、可水平扩展、数据持久可靠 |
| 缺点 | 单点、无备份冗余、扩展性差 | 比 A 多一点成本与配置 | 成本高、运维复杂，MVP 阶段过度设计 |
| 适用阶段 | **现在（MVP）** | 小范围正式使用 | 用户量上升后再演进 |

**选型建议**：当前直接用 **方案 A**。当需要正式域名对外、要求 HTTPS 与更稳的静态分发时，平滑升级到 **方案 B**（仅把前端从本机 Nginx 迁到 OSS、挂域名+证书）。方案 C 留待 V2，不要在 MVP 阶段提前引入。

---

## 3. 大模型（LLM）选择

learn-agent 通过 **OpenAI 兼容接口**调用大模型（`base-url` / `api-key` / `model` 可配置），因此可无缝接入支持 OpenAI 协议的服务。

### 3.1 首选：阿里云百炼（DashScope）/ 通义千问 OpenAI 兼容模式

- **理由**：与阿里云生态同账号计费、国内访问稳定、按量付费、提供 OpenAI 兼容端点，迁移成本几乎为零。
- **api-key 获取**：登录阿里云 → 进入「百炼（Bailian / Model Studio）」控制台 → 开通服务 → 在「API-KEY 管理」中创建并复制 `sk-xxxx`。
- **OpenAI 兼容 base-url**（以官网文档为准，常见为）：

```
OPENAI_BASE_URL = https://dashscope.aliyuncs.com/compatible-mode/v1
OPENAI_API_KEY  = sk-你的百炼key
OPENAI_MODEL    = qwen-plus            # 也可 qwen-turbo（更省）/ qwen-max（更强）
```

- **模型选型与成本**：
  - `qwen-turbo`：最省，适合 MVP 高频/低成本场景。
  - `qwen-plus`：性价比均衡（推荐默认）。
  - `qwen-max`：能力最强、单价最高，按需使用。
- 价格按 **输入/输出 token 分别计费**，**以百炼官网实时价格为准**；MVP 单用户量级通常每月只有几元到几十元。

### 3.2 切换到其他 OpenAI 兼容服务

由于走 OpenAI 协议，切换**只需改 3 个环境变量**，代码无需改动：

| 服务 | base-url（示例，以各家官网为准） |
| --- | --- |
| OpenAI 官方 | `https://api.openai.com/v1` |
| 阿里云百炼 | `https://dashscope.aliyuncs.com/compatible-mode/v1` |
| DeepSeek | `https://api.deepseek.com/v1` |
| 月之暗面 Kimi | `https://api.moonshot.cn/v1` |
| 自建 vLLM / Ollama | `http://内网地址:端口/v1` |

切换方式：修改下文 `EnvironmentFile`（`/etc/learn-agent/learn-agent.env`）中的 `OPENAI_BASE_URL` / `OPENAI_API_KEY` / `OPENAI_MODEL`，然后 `systemctl restart learn-agent` 即可。

---

## 4. 最省方案（A）部署步骤（步骤化、可操作）

### Step 1：购买/准备轻量应用服务器

- **产品**：阿里云**轻量应用服务器（Simple Application Server, SAS）**。
- **地域**：面向国内用户选**离用户近**的地域（如华东1-杭州、华北2-北京）；若服务器在中国大陆且要绑域名对外，需 **ICP 备案**（见 Step 8）。
- **规格建议**：**2核2G**（含固定带宽如 3–5 Mbps + 系统盘 40–60G）。
  - 2核2G 对 MVP（单用户、H2 本地、外部 LLM）**够用**：jar 堆内存建议 `-Xmx768m~1g`，给 Nginx + 系统留余量。
  - 若日志/缓存吃紧或并发上来，可升 **2核4G**。
- **镜像**：选择纯净 **Ubuntu 22.04 LTS** 或 Alibaba Cloud Linux / CentOS 系列（本文以 Ubuntu/Debian 系命令为例）。

### Step 2：安全组 / 防火墙

仅开放必要端口（详见第 7 节安全）：

- 入方向放行：**22（SSH）、80（HTTP）、443（HTTPS）**。
- **不要**对公网开放 `8080`（后端只监听 `127.0.0.1`，由 Nginx 反代）。

### Step 3：安装 JDK 21 与 Nginx

```bash
# 更新源
sudo apt update

# 安装 JDK 21（Ubuntu 22.04 可用 OpenJDK 21；如源中没有可用 SDKMAN 或 Adoptium 仓库）
sudo apt install -y openjdk-21-jdk
java -version    # 确认 21

# 安装 Nginx
sudo apt install -y nginx
sudo systemctl enable --now nginx
```

> 若 apt 源无 `openjdk-21-jdk`，可用 [Adoptium/Temurin](https://adoptium.net) 仓库或 SDKMAN 安装 Temurin 21。

### Step 4：本地构建产物

```bash
# 前端（在 frontend/ 目录）
cd frontend
npm ci            # 或 npm install
npm run build     # 产出 dist/

# 后端（在 backend/ 目录）
cd ../backend
mvn clean package -DskipTests   # 产出 target/learn-agent-*.jar
```

### Step 5：上传部署

在服务器上准备目录：

```bash
sudo mkdir -p /opt/learn-agent/data        # 后端 jar + H2 数据
sudo mkdir -p /var/www/learn-agent          # 前端静态文件
sudo mkdir -p /etc/learn-agent              # 环境变量文件
```

从本地上传（示例，替换 IP/路径）：

```bash
# 后端 jar
scp backend/target/learn-agent-*.jar root@<服务器IP>:/opt/learn-agent/app.jar

# 前端 dist（整目录）
scp -r frontend/dist/* root@<服务器IP>:/var/www/learn-agent/
```

### Step 6：用 systemd 守护后端 jar

**环境变量文件** `/etc/learn-agent/learn-agent.env`（key 不入代码库，权限 600）：

```ini
# /etc/learn-agent/learn-agent.env
OPENAI_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode/v1
OPENAI_API_KEY=sk-你的百炼key
OPENAI_MODEL=qwen-plus
# 其它可选：Spring 端口、H2 路径等
SERVER_PORT=8080
JAVA_OPTS=-Xms256m -Xmx1g
```

```bash
sudo chmod 600 /etc/learn-agent/learn-agent.env
```

**systemd unit** `/etc/systemd/system/learn-agent.service`：

```ini
[Unit]
Description=learn-agent backend (Spring Boot)
After=network.target

[Service]
Type=simple
User=www-data
WorkingDirectory=/opt/learn-agent
# 环境变量文件（含 LLM key），key 不入代码库
EnvironmentFile=/etc/learn-agent/learn-agent.env
# 后端只监听本机，由 Nginx 反代；H2 落在 data 目录
ExecStart=/usr/bin/java $JAVA_OPTS -jar /opt/learn-agent/app.jar \
  --server.address=127.0.0.1 \
  --server.port=${SERVER_PORT}
SuccessExitStatus=143
Restart=on-failure
RestartSec=5
# 资源/安全加固（可选）
NoNewPrivileges=true

[Install]
WantedBy=multi-user.target
```

> 说明：`OPENAI_BASE_URL/API_KEY/MODEL` 通过 `EnvironmentFile` 注入进程，Spring 可用 `${OPENAI_API_KEY}` 等读取（确保 `application.yml` 里用占位符引用环境变量，而不是硬编码）。

启动与开机自启：

```bash
sudo chown -R www-data:www-data /opt/learn-agent
sudo systemctl daemon-reload
sudo systemctl enable --now learn-agent
sudo systemctl status learn-agent --no-pager
journalctl -u learn-agent -f      # 看日志
```

### Step 7：Nginx 配置（反代 /api + SSE + SPA fallback）

`/etc/nginx/sites-available/learn-agent.conf`（或 `conf.d/learn-agent.conf`）：

```nginx
server {
    listen 80;
    server_name _;   # 有域名时改为 your-domain.com

    # 前端静态文件（SPA）
    root /var/www/learn-agent;
    index index.html;

    # 静态资源缓存（可选）
    location /assets/ {
        expires 7d;
        add_header Cache-Control "public, max-age=604800, immutable";
    }

    # 后端 API 反向代理（含 SSE 流式）
    location /api/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;

        # —— SSE 关键配置 ——
        proxy_buffering off;            # 关闭缓冲，token 实时下发
        proxy_cache off;
        proxy_set_header Connection '';  # 保持长连接
        chunked_transfer_encoding on;
        proxy_read_timeout 3600s;        # SSE 长连接，避免被超时切断
        proxy_send_timeout 3600s;
    }

    # SPA：其余请求 fallback 到 index.html（前端路由）
    location / {
        try_files $uri $uri/ /index.html;
    }
}
```

启用并重载：

```bash
sudo ln -s /etc/nginx/sites-available/learn-agent.conf /etc/nginx/sites-enabled/
sudo rm -f /etc/nginx/sites-enabled/default     # 移除默认站点（可选）
sudo nginx -t                                    # 测试配置
sudo systemctl reload nginx
```

此时通过 `http://<服务器IP>/` 即可访问前端，`/api/**` 会转发到后端，SSE 流式正常。

### Step 8：备案与 HTTPS（绑域名后）

- **ICP 备案**：**中国大陆服务器 + 域名对外提供网站服务，必须完成 ICP 备案**（通过阿里云备案系统提交，周期约 1–20 个工作日）。仅用 IP 调试可跳过。
- **免费 SSL 证书**：阿里云提供**免费 DV 证书**（数字证书管理服务，个人测试额度）。申请后下载 Nginx 格式证书，配置 443：

```nginx
server {
    listen 443 ssl;
    server_name your-domain.com;
    ssl_certificate     /etc/nginx/ssl/your-domain.pem;
    ssl_certificate_key /etc/nginx/ssl/your-domain.key;
    # ... 其余 location 同上 ...
}
# 80 -> 443 跳转
server {
    listen 80;
    server_name your-domain.com;
    return 301 https://$host$request_uri;
}
```

> 也可用 Certbot + Let's Encrypt 免费证书自动续期（需域名已解析且备案通过）。

---

## 5. 成本优化建议清单

- **包年包月 vs 按量**：稳定长期运行选**包年包月**（轻量服务器年付折扣明显，单位月成本最低）；临时验证/不确定时长用**按量付费**，闲置即释放。
- **轻量应用服务器优先于 ECS**：MVP 阶段 SAS 比同规格 ECS 更便宜、含固定流量包，省心省钱。
- **抢占式实例（Spot）**：仅适合可中断的离线/批处理任务，**不适合**承载在线服务的 learn-agent（随时可能被回收）。
- **函数计算 FC（Serverless）跑后端是否更省？**
  - 适合：**极低频、突发**流量，按调用计费、空闲零成本。
  - 不适合本项目的点：① 后端是**长连接 SSE 流式**，FC 对长连接/流式有约束且配置更复杂；② H2 **本地文件**在 FC 无状态环境难以持久化（需换 RDS/对象存储）。
  - 结论：**MVP 阶段单机 jar + systemd 更简单更可控**；除非访问极稀疏，否则 FC 不一定更省，且改造成本高。可作为 V2 评估项。
- **前端用 OSS + CDN 近乎免费**：静态文件放 OSS（按量存储/流量极低），叠加 CDN 加速，小流量下月成本常在几元内，且把静态流量从服务器卸载，可进一步降低服务器带宽规格。
- **LLM 成本控制**：用**百炼按量付费**，默认 `qwen-turbo/qwen-plus`，对 prompt 做精简、设置 `max_tokens` 上限、必要时加本地缓存；按月查看用量。
- **关停闲置资源**：非生产时段/Demo 结束后及时**停机或释放**按量资源；删除无用快照、未挂载磁盘、闲置公网 IP（EIP 闲置也计费）。
- **带宽优化**：带宽按需选最小档；大流量走 CDN，避免直接顶在服务器公网带宽上。

---

## 6. 安全提示

- **安全组最小化**：入方向**仅放行 80 / 443 / 22**；SSH 建议改默认端口或限制来源 IP，并优先用密钥登录、禁用 root 密码登录。
- **后端不暴露公网**：jar 监听 `127.0.0.1:8080`，仅 Nginx 可访问，公网无法直连。
- **api-key 只走环境变量**：`OPENAI_API_KEY` 放在 `/etc/learn-agent/learn-agent.env`（权限 600），**绝不写进代码或提交到 git**；`.gitignore` 应忽略任何 `.env`。
- **H2 文件备份**：H2 数据文件在 `/opt/learn-agent/data/*.mv.db`，定期备份：
  ```bash
  # 简单定时备份（crontab 每日 3 点）
  0 3 * * * tar -czf /opt/learn-agent/backup/h2-$(date +\%F).tgz /opt/learn-agent/data/ \
            && find /opt/learn-agent/backup -name 'h2-*.tgz' -mtime +14 -delete
  ```
  可进一步把备份同步到 OSS（`ossutil cp`）异地留存。
- **系统更新**：定期 `apt upgrade`，及时修补；Nginx/JDK 保持安全版本。

---

## 附录 A：一键部署脚本骨架

完整脚本见项目 `deploy/deploy-aliyun.sh`（**模板，需自行填写服务器 IP 等变量；默认不直接执行真实部署**）。核心思路：

1. 本地构建前端 `dist` 与后端 `jar`；
2. `scp` 上传到服务器对应目录；
3. 远程 `systemctl restart learn-agent` + `nginx -s reload`。

```bash
#!/usr/bin/env bash
# 仅为思路示意，完整版见 deploy/deploy-aliyun.sh
set -euo pipefail
SERVER_IP="<填写你的服务器IP>"
SSH_USER="root"

# 1. 构建
( cd frontend && npm ci && npm run build )
( cd backend  && mvn clean package -DskipTests )

# 2. 上传
scp backend/target/learn-agent-*.jar  "${SSH_USER}@${SERVER_IP}:/opt/learn-agent/app.jar"
scp -r frontend/dist/*                 "${SSH_USER}@${SERVER_IP}:/var/www/learn-agent/"

# 3. 重启服务
ssh "${SSH_USER}@${SERVER_IP}" "sudo systemctl restart learn-agent && sudo nginx -t && sudo systemctl reload nginx"
```

---

## 附录 B：常见问题（FAQ）

- **SSE 没有流式、整段才返回？** 检查 Nginx 是否 `proxy_buffering off;`，并确认未被 CDN 缓冲；后端响应头 `Content-Type: text/event-stream`、`Cache-Control: no-cache`。
- **502 Bad Gateway？** 后端未启动或端口不对；`systemctl status learn-agent`、`journalctl -u learn-agent` 排查。
- **前端刷新 404？** 确认 `try_files $uri $uri/ /index.html;` 已配置（SPA fallback）。
- **换大模型？** 改 `/etc/learn-agent/learn-agent.env` 三个变量后 `systemctl restart learn-agent`。

---

> 文档版本：MVP v1 ｜ 维护建议：随阿里云价格与项目演进同步更新本文。
