# 面试题练习助手全栈项目设计与交付报告

## 执行摘要

你给出的参考仓库 **Snailclimb/interview-guide**，本质上已经不是单纯的题库仓库，而是一个基于 **Spring Boot + Spring AI + PostgreSQL/pgvector + Redis + S3 兼容对象存储** 的 AI 面试平台；它当前后端走的是 **Spring Boot 4.0.1 + Java 21**，前端是 **React + Vite**，并且显式使用了 **Redis Stream 异步任务、结构化输出包装、`resources/prompts/` 提示词模板** 等工程化做法。你的项目不需要照抄它的技术版本和 UI 栈，但非常适合借鉴它的“模块化分层 + AI 调用工程化 + 对象存储 + 异步导入”的思路。citeturn17search3turn1view1turn17search0

结合你明确提出的约束，我建议把稳定基线锁在 **Java 17 + Spring Boot 3.5.x + Spring AI 1.1.7 + PostgreSQL 16/pgvector + Redis 7 + MinIO**，前端采用 **Vue 3 + Vite + Pinia + Element Plus**。原因很直接：Spring Boot 3.x 从 3.0 起就以 Java 17 为最低版本，而 Spring AI 官方文档写明 **1.1.x 支持 Spring Boot 3.4.x/3.5.x**；截至 2026 年 6 月，Spring Boot 官方稳定分支中仍列出 3.5.x，Spring AI 1.1.7 也是当前稳定线，因此这组组合比直接照搬参考项目当前的 Boot 4 / Java 21 / React 更符合你的约束，也更适合“立刻开做”。citeturn18search7turn19search2turn19search4turn16search7

在产品与工程边界上，这个项目最合理的定位不是“做另一个大而全 AI 面试平台”，而是做一个 **个人使用、小而美、能够通过 Markdown 持续沉淀题库并驱动间隔复习的练习助手**。核心设计应当是：**原始 Markdown 为事实源**，数据库里单独维护“源文档、切片、规范化题卡、主题树、用户复习状态”；Markdown 导入后先做结构化切片，再用 LLM 抽取成题卡，之后用“**精确哈希 → 向量召回候选 → LLM 结构化判重**”完成融合；练习界面则采用“先看题、再显示答案、再自评分”的闪卡流，评分结果直接喂给间隔重复调度器。Spring AI 可以用 `PromptTemplate`、`ChatClient`、`BeanOutputConverter` 和原生结构化输出把这条链路做得比较稳，PGvector 能承担相似题召回，Java-FSRS 能承担真正可用的遗忘曲线调度。citeturn20view0turn20view2turn20view4turn3search14turn25search9turn9search11

从前端交互看，上传页最容易踩坑的是“Markdown 里的本地图片”。单独上传一个裸 `.md` 文件时，只有远程图片 URL 能天然工作；如果你要支持本地相对路径图片，工程上必须提供两条导入路径之一：要么在编辑器里**拖拽/粘贴图片并即时上传回写 URL**，要么支持 **`.zip` 打包导入**。在 Vue 生态里，**md-editor-v3** 已经原生支持图片上传、文章预览和 KaTeX；如果你更想要类似 Typora 的即时渲染体验，**Vditor** 也是成熟备选。公式渲染首选 **KaTeX**，因为它同步、快；只有当你真的需要更广泛的 TeX/MathML 能力时，再切到 **MathJax**。citeturn13view2turn13view4turn6search25turn7search8turn7search19

## 参考项目与技术选型

参考仓库最值得借鉴的不是“版本号”，而是它的**工程组织方式**。它把公共能力放在 `common/`，基础设施放在 `infrastructure/`，业务模块放在 `modules/`，并明确要求 Controller 只路由、Service 负责编排、Repository 负责持久化；AI 调用统一通过 Provider Registry 获取 `ChatClient`，结构化输出通过专门包装器处理，提示词文件放在 `resources/prompts/`，异步任务则用 Redis Stream 来做。这种组织方式非常适合移植到你的项目，只需要把业务模块换成 `auth`、`topic`、`source`、`question`、`practice`、`ai`、`storage` 即可。citeturn1view1turn17search0

| 组件 | 推荐方案 | 可替换方案 | 取舍结论 |
|---|---|---|---|
| 后端基线 | Java 17 + Spring Boot 3.5.x + Maven | Java 21 / Gradle | 先求稳定和兼容；想贴近参考仓库再换 Java 21/Gradle |
| AI 集成 | Spring AI 1.1.7 | 纯 SDK 手写调用 | 用 Spring AI，结构化输出、观测、Provider 抽象更省事 |
| 主数据库 | PostgreSQL 16 + pgvector | MySQL 8 + 纯文本判重 | 需要相似题召回时，PGvector 明显更顺手 |
| 缓存与队列 | Redis 7 | 只用本地缓存/线程池 | 先用 Redis 做 token、限流、due queue；异步导入可后续升级 Stream |
| 对象存储 | MinIO 开发 / S3 生产 | 本地磁盘 | 对图片、Markdown 资源、导出文件都更稳 |
| Markdown 后端解析 | commonmark-java | flexmark-java | 默认 commonmark-java；要更多扩展和源码位置信息时再上 flexmark |
| Markdown 编辑器 | md-editor-v3 | Vditor | 默认 md-editor-v3；若你更在意 Typora 风格体验，切 Vditor |
| 公式渲染 | KaTeX | MathJax | 默认 KaTeX；只有碰到宏、MathML 等需求才切 MathJax |
| 间隔重复 | Java-FSRS | 简化 SM-2 | 如果要做出“面试亮点”，优先 Java-FSRS；MVP 也可先简化 SM-2 |

上表并不是拍脑袋选型。**Spring AI 1.1.x 对 Boot 3.5.x 的兼容性**、**PGvector 的一等支持**、**PromptTemplate 与结构化输出能力**都有官方文档兜底；编辑器侧 **md-editor-v3** 已明确支持图片上传、预览和 KaTeX，**Vditor** 已明确支持即时渲染、公式与上传；Markdown 后端解析侧，**commonmark-java** 提供 AST 解析与重新渲染，**flexmark-java** 则强调扩展性和源码位置跟踪。citeturn19search2turn20view2turn3search14turn13view2turn13view4turn28search0turn28search1

前端基础设施方面，**Pinia** 适合做模块化 store，**Vue Router** 的导航守卫正好用于登录态校验，**Element Plus** 既提供 `Tree`、`Card`、`Upload`、`Container` 这些你首页和上传页直接会用到的组件，也提供面向 Vite 的按需导入方案；而 **Vite** 天生就是把产物打成静态资源，适合被 Nginx 或静态站点直接托管。这意味着你可以把部署方案固化成“**Nginx 同源托管前端并反代 `/api`**”，从而避免生产态 CORS、Cookie 域、CSRF 这些额外复杂度。citeturn0search7turn6search15turn24search14turn24search0turn24search1turn24search4turn24search3turn6search14

## 目标架构与关键流程

这个项目最适合采用“**同源单体 + 可升级异步导入**”的架构。也就是说，生产部署时由 Nginx 暴露一个域名，前端静态资源和 `/api` 都走同源；后端是一个 Spring Boot 单体，但内部模块边界清晰；数据库中同时保留题库事实源与用户学习状态；Redis 做 token 黑名单、限流和到期队列加速；对象存储负责图片与附件；LLM 只在导入、归一化、判重、补充解释时介入，而不阻塞主练习链路。这样的边界既保留了参考仓库的“AI 工程味”，又不会把一个个人项目做成难以落地的分布式系统。citeturn17search3turn17search0turn10search21

首页布局建议严格贴合你的要求：左侧用 **Element Plus `el-tree`** 渲染主题树，支持多选主题过滤；中间用 **`el-card`** 承载题卡，默认只展示题面与少量元信息；点击“显示答案”后，卡片底部切换为答案区和四个自评分按钮（`Again/Hard/Good/Easy` 或中文“忘了/模糊/会/秒会”），这样才能真正驱动 FSRS 或 SM-2；上传页则使用 **`el-upload` + `md-editor-v3`**，既支持文件导入，也支持粘贴 Markdown 文本并进行即时预览。上传页和个人题库页通过 **Vue Router 导航守卫**拦截未登录访问，状态统一落 Pinia。citeturn24search0turn24search1turn24search4turn6search15turn13view2

Markdown 展示层我建议采用“**客户端渲染优先，服务端只保存原文与切片**”的方案。原因是：`markdown-it` 默认就把原生 HTML 关闭为 `html: false`，更适合处理不完全可信的用户内容；它插件化强，和 KaTeX、代码高亮、目录等功能拼起来很自然；再叠一层 **DOMPurify** 做 HTML 清洗，就能把绝大多数 XSS 风险挡在浏览器侧。公式层用 KaTeX 处理 `$...$` 与 `$$...$$`，如果后续你确实需要更强的 TeX 兼容或 MathML，再单独切到 MathJax。citeturn14search0turn12search0turn6search22turn6search25turn7search8turn7search19

```mermaid
flowchart LR
  U[Vue3 SPA] --> N[Nginx 同源入口]
  N --> B[Spring Boot API]
  B --> PG[(PostgreSQL 16 + pgvector)]
  B --> R[(Redis 7)]
  B --> O[(MinIO / S3)]
  B --> L[LLM Provider]
```

```mermaid
flowchart TD
  A[Markdown 文本 / .md / .zip] --> B[Upload API]
  B --> C[source_document]
  B --> D[source_asset]
  C --> E[CommonMark 切片器]
  E --> F[source_segment]
  F --> G[LLM 结构化抽题]
  G --> H[判重与合并]
  H --> I[question / question_variant / question_topic]
  I --> J[review_card]
  J --> K[Redis due queue]
  K --> L[练习首页闪卡流]
```

真正支持“Markdown 图片上传”的关键不是渲染，而是**导入协议**。如果用户在编辑器里拖拽或粘贴图片，`md-editor-v3` 能直接触发上传回调，后端可以先给出对象存储直传 URL，再把 Markdown 图片链接重写为稳定对象 URL；如果是文件导入，建议额外支持 `.zip` 包（内含 `doc.md` 与相对路径资源），导入时统一上传资源并重写链接。这样，你既兼容在线编辑，也兼容离线整理过的笔记包。MinIO 与 S3 都支持 **presigned URL**，这正好适合把大文件流量从后端转移出去。citeturn13view2turn15search0turn15search5turn15search9

## 数据模型与接口契约

认证层建议做成“**短 access token + 长 refresh token + 轮换刷新**”。JWT 本身就是 RFC 7519 定义的紧凑、URL-safe claims 载体；Spring Security 的 Resource Server 默认也就是从 `Authorization` 头里解析 Bearer Token，并且可以配置成 `SessionCreationPolicy.STATELESS`。但要注意：**浏览器里的无状态应用并不天然免疫 CSRF**。因此，如果 refresh token 放在 HttpOnly Cookie 里，刷新接口就必须再加 `SameSite`、`Origin/Referer` 校验，或者直接走 `CookieCsrfTokenRepository` 的双提交方案；否则你虽然“无 session”，仍可能被浏览器自动带 cookie 的特性打到。citeturn4search3turn4search19turn4search1turn26search4turn26search2turn26search11

| 表名 | 关键字段 | 用途 |
|---|---|---|
| `app_user` | `id, email, password_hash, nickname, status, created_at` | 用户账户 |
| `refresh_token_session` | `id, user_id, family_id, jti_hash, expires_at, revoked_at, rotated_from_id, user_agent, ip` | refresh token 轮换与吊销 |
| `topic` | `id, parent_id, name, slug, path, sort_order` | 左侧主题树 |
| `source_document` | `id, user_id, title, source_type, raw_markdown, sha256, import_status, created_at` | 原始 Markdown 事实源 |
| `source_asset` | `id, document_id, object_key, public_url, mime_type, size_bytes, checksum` | 图片/附件元数据 |
| `source_segment` | `id, document_id, segment_index, heading_path, raw_md, plain_text, image_refs_json, formula_refs_json, llm_status, exact_hash` | 切片结果 |
| `question` | `id, canonical_key, stem_md, answer_md, ai_explanation_md, occurrence_count, difficulty_label, status, created_at, updated_at` | 规范化后的题卡 |
| `question_variant` | `id, question_id, segment_id, variant_md, normalized_hash, merge_confidence` | 题目变体与来源映射 |
| `question_topic` | `question_id, topic_id, confidence, is_primary` | 多主题归类 |
| `review_card` | `id, user_id, question_id, state, stability, difficulty, due_at, last_review_at, review_count, lapse_count` | 按用户维护复习状态 |
| `review_log` | `id, review_card_id, grade, reviewed_at, response_ms, scheduler_snapshot_json` | 每次评分日志 |
| `import_job` | `id, user_id, document_id, status, progress, total_segments, processed_segments, error_message` | 导入任务与进度 |

| Redis Key | 类型 | 说明 |
|---|---|---|
| `auth:access:deny:{jti}` | String | access token 黑名单，TTL 到 token 过期 |
| `auth:refresh:deny:{jti}` | String | refresh token 黑名单，TTL 到 token 过期 |
| `auth:refresh:family:{familyId}` | String | 当前 refresh token family 指针 |
| `practice:due:{userId}` | ZSet | score=`due_at_epoch_ms`，member=`review_card_id` |
| `ratelimit:{route}:{principal}` | ZSet / String | 登录、上传、LLM、搜索限流 |
| `import:lock:{jobId}` | String | 导入任务幂等锁 |
| `import:stream` | Stream | 可选，P1 升级为 Redis Stream 异步导入时使用 |

Redis 这里的两种主力数据结构很契合你的需求：**Sorted Set** 天生就是“按 score 排序的唯一成员集合”，非常适合做到期题队列；而 **EXPIRE / EXPIREAT / PXAT** 适合让 token 黑名单和幂等锁自动失效。至于限流，如果你想做得稳一点，Redis 官方也给出了基于计数器、滑动窗口或令牌桶的方案；参考仓库则进一步把限流抽成了注解+AOP+Lua，这条路线你完全可以后续补上。citeturn5search0turn5search1turn5search3turn5search13turn17search0

| 方法 | 路径 | 请求体 / 查询参数 | 响应体核心字段 |
|---|---|---|---|
| `POST` | `/api/auth/register` | `email, password, nickname` | `userId` |
| `POST` | `/api/auth/login` | `email, password` | `accessToken, expiresIn, user`; 同时写 refresh cookie |
| `POST` | `/api/auth/refresh` | 无 body；依赖 refresh cookie + CSRF header | `accessToken, expiresIn` |
| `POST` | `/api/auth/logout` | 可选 `allDevices` | `success` |
| `GET` | `/api/auth/me` | 无 | `user` |
| `GET` | `/api/topics/tree` | `includeCounts=true/false` | `topicTree[]` |
| `POST` | `/api/assets/images` | multipart 文件 | `url, objectKey` |
| `POST` | `/api/assets/images/presign` | `filename, contentType` | `uploadUrl, objectKey, publicUrl` |
| `POST` | `/api/documents/imports/text` | `title, markdown` | `jobId, documentId` |
| `POST` | `/api/documents/imports/file` | `.md` 或 `.zip` multipart | `jobId, documentId` |
| `GET` | `/api/import-jobs/{jobId}` | 无 | `status, progress, stats` |
| `GET` | `/api/practice/next` | `topicIds, mode=due|mixed, includeNew=true` | `card` |
| `POST` | `/api/practice/review` | `reviewCardId, questionId, grade, responseMs` | `nextDueAt, nextPreview` |
| `GET` | `/api/questions/{id}` | 无 | `question, topics, provenance` |
| `GET` | `/api/questions/search` | `q, topicIds, page, size` | `items[], total` |

为了让间隔重复真正工作，`/api/practice/next` 返回的并不是“裸题目”，而是一个 **review card**。也就是说，前端先渲染题面；用户点击“显示答案”后，再展示答案、来源、上次复习时间和评分按钮；用户点击评分后，后端更新 `review_card`、写入 `review_log`、刷新 Redis due queue，并返回下一题的轻量预览。这样 UI 与调度器是严格对齐的，不会出现“只是看题，没法反馈记忆状态”的伪复习。这里如果你暂时不用 Java-FSRS，MVP 也可以先做成四档评分映射到简化 SM-2。citeturn25search9turn9search11

安全上，上传与渲染这两层必须单独兜住。OWASP 的文件上传与输入校验建议都很明确：**只允许白名单扩展名、不要信任 `Content-Type`、要改写文件名、限制文件大小、限制只有授权用户能上传**；Markdown 渲染端则要把原生 HTML 关掉或严格清洗，并做 URL 协议白名单，避免 `javascript:` 之类的 XSS/DOM-based XSS。citeturn27search0turn27search1turn11search1turn11search2turn12search0

统一响应建议保持一个简单包裹体：

```json
{
  "code": 0,
  "message": "ok",
  "data": {},
  "traceId": "01JX..."
}
```

## LLM与内容处理策略

LLM 集成层建议完全沿着 **Spring AI 的结构化输出路线** 来做，而不是把模型响应当随意文本去“正则抽 JSON”。Spring AI 的 `PromptTemplate` 允许你把提示词放到 classpath 资源中；`BeanOutputConverter` 可以从 Java 类自动生成 JSON Schema；支持原生结构化输出的模型还能通过 `AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT` 直接让模型按 schema 出结果；如果结构化输出不合法，则可以借助 **Recursive Advisor** 做“验证失败后重试”。参考仓库里实际上也已经把这件事抽象成 `StructuredOutputInvoker` 和 `resources/prompts/` 的提示词目录结构了。citeturn20view0turn20view2turn20view4turn3search1turn17search0

判重与合并不要一上来就“每题都问 LLM 是否重复”，那样成本会很高。更稳的做法是三段式：先用 `exact_hash` 做**精确去重**；再用 embeddings + PGvector 做**候选召回**；最后只对 top-K 候选调用一次结构化合并判定。Spring AI 官方已经提供 Embeddings API 与 PGvector VectorStore；FSRS/Java-FSRS 则负责把用户对题卡的评分转成 `stability / difficulty / due_at` 的更新。这样，LLM 只做它真正擅长的“语义归一化”和“模糊判重”，而不是承担数据库职责。citeturn3search3turn3search14turn25search9turn9search11

模型成本控制也完全可以工程化。Spring AI 的观测模块会暴露 `gen_ai.client.token.usage` 这类 token 使用指标；聊天模型还有统一的 retry 配置；原生结构化输出相比“提示模型输出 JSON 文本”更可靠、重试更少。基于这些能力，我建议把导入链路拆成“**便宜模型优先、昂贵模型兜底**”：普通切片抽题、主题归类、补齐字段用小模型；只有当相似度接近阈值、或者 answer 缺失且用户主动要求“AI 扩展解释”时，再用更强模型。每批导入按 token 预算切分，而不是按“一个文件一次请求”粗暴处理。citeturn21search0turn0search9turn20view2

如果你要保留 LLM Provider 的可替换性，最省成本的是同时支持两条线路：一条是 **OpenAI-compatible / Azure OpenAI** 之类的云服务，优点是 JSON Schema 结构化输出成熟；另一条是 **Ollama** 本地推理，优点是数据不出机、开发体验统一。Spring AI 官方同时支持这两种模式，而且 Ollama 也已经提供 `json` / `json schema` 两种结构化输出路径。citeturn20view3turn0search17turn3search10

```mermaid
sequenceDiagram
  participant API as Import API
  participant W as Import Worker
  participant VS as Vector Recall
  participant LLM as Spring AI ChatClient
  participant DB as PostgreSQL

  API->>DB: 保存 source_document / source_segment / import_job
  API-->>W: 提交后台任务
  W->>DB: 读取待处理 segment 批次
  W->>VS: embedding 相似召回 top-K 候选
  VS-->>W: candidate question ids
  W->>LLM: 结构化抽题 prompt
  LLM-->>W: QuestionBatch JSON
  W->>LLM: 仅对歧义候选做 merge 判定
  LLM-->>W: MERGE / KEEP_SEPARATE JSON
  W->>DB: upsert question / variant / topic / review_card
  W->>DB: 更新 import_job 进度
```

Prompt 文件建议全部放进 `backend/src/main/resources/prompts/`，并使用 **`<var>` 分隔符**，因为 Spring AI 文档明确提到：如果 prompt 中嵌 JSON，改用 `< >` 比默认 `{ }` 更不容易和 JSON 花括号冲突。citeturn20view0

下面这三个模板已经足够支撑第一版实现。

```text
# prompts/import-parse-question.st

<System>
你是“面试题导入清洗器”。你的唯一任务是：
1. 从输入 Markdown 片段中抽取 0 到 N 张题卡；
2. 不补造事实；
3. 保留代码块、LaTeX、图片链接；
4. 如果答案不存在，answer_md 置空，needs_answer=true；
5. topics 只能从给定 taxonomy 中选择 1~3 个；
6. 输出必须符合 JSON Schema，禁止解释性文本。

<User>
taxonomy:
<taxonomy_json>

segment_markdown:
<segment_markdown>
```

```text
# prompts/merge-question.st

<System>
你是“题目合并判定器”。
请判断 candidate_a 与 candidate_b 是否是同一张规范化题卡。
判定标准：
- 问题本质一致；
- 只是措辞、顺序、代码语言版本、标题包装不同，可 MERGE；
- 关注点不同、考点不同、答案边界不同，不可 MERGE。
输出 JSON:
{
  "decision": "MERGE" | "KEEP_SEPARATE",
  "confidence": 0.0,
  "merged_stem_md": "",
  "merged_answer_md": "",
  "reason": ""
}

<User>
candidate_a:
<a_json>

candidate_b:
<b_json>
```

```text
# prompts/generate-explanation.st

<System>
你是“面试题扩展解释生成器”。
你只能基于给定题面、已有标准答案和提供的上下文生成“AI 扩展解释”。
禁止修改 source_answer_md，禁止虚构出处。
输出 Markdown，结构为：
- 核心结论
- 面试回答模板
- 易错点
- 延伸问题

<User>
question:
<question_md>

source_answer_md:
<source_answer_md>

context:
<context_md>
```

Markdown 存储与渲染建议采用“双轨制”：**数据库永远存 raw markdown**；前端练习页与上传预览采用 `markdown-it + DOMPurify + KaTeX` 客户端渲染；只有当你日后要做分享页、邮件、PDF 导出时，再引入 `commonmark-java` 或 `flexmark-java` 的服务端渲染路径。这样做的好处是，平时练习链路保持轻、快、可交互，同时保留未来做服务端产物输出的空间。citeturn14search0turn12search0turn28search0turn28search1turn6search25

## 交付计划与Coding Agent工作指南

交付节奏建议切成两个极短 sprint。**第一个 sprint** 只做登录、主题树、Markdown 导入、切片抽题、练习流、基础间隔复习；**第二个 sprint** 再补判重优化、对象存储直传、Redis due queue、CI/CD、观测指标。这样才能保证项目很快进入“能演示、能讲故事、能继续扩展”的状态，而不是长时间停留在基础设施搭建阶段。citeturn10search21turn22search0

| 任务包 | 归属 | 关键产物 | 验收标准 |
|---|---|---|---|
| 项目骨架与模块分层 | Backend | `common/auth/topic/source/question/practice/ai/storage` 包结构 | 能启动，OpenAPI 可见，统一异常与响应可用 |
| JWT 登录与刷新 | Backend | 登录、刷新、登出、当前用户接口 | access/refresh 流闭环，refresh 轮换有效 |
| Markdown 导入链路 | Backend | 文本导入、文件导入、import_job、切片器 | 上传后能看到 job 状态，能产出题卡 |
| 题目规范化与判重 | Backend | LLM prompt、QuestionBatch 转换、merge service | 同题重复导入会累加 `occurrence_count` |
| 间隔复习调度 | Backend | `review_card`、`review_log`、scheduler service | 评分后 `due_at` 会变化，首页可拿到下一题 |
| 前端外壳与路由 | Frontend | `/login`、`/`、`/upload` 路由 | 基础导航和守卫可用 |
| 首页闪卡流 | Frontend | 左主题树、中题卡、自评分交互 | 可筛主题、显示答案、提交评分、下一题 |
| 上传页 | Frontend | 文本粘贴、`.md/.zip` 上传、预览 | 可上传、预览、展示导入进度 |
| Docker 化 | Infra | `compose.yml`、双 Dockerfile、Nginx 反代 | `docker compose up -d` 可跑通全链路 |
| 测试与 CI | Infra/QA | 后端集成测试、前端单测、E2E、GitHub Actions | PR 自动构建测试，主分支可出镜像 |

Docker Compose 的服务面建议维持在 **5 个默认服务 + 若干 profile 可选服务**：`postgres`、`redis`、`minio`、`backend`、`frontend` 为默认；`ollama`、`prometheus` 可放 profile。Docker 官方明确推荐用 `healthcheck` + `depends_on` 管理启动时序、用 named volumes 管持久化；参考仓库的 compose 也是这套思路，甚至已经把 `postgres + redis + minio + app + frontend` 组合跑通了。citeturn10search2turn10search1turn17search1

| 服务 | 是否默认 | 作用 | 数据卷 |
|---|---|---|---|
| `postgres` | 是 | 业务数据、向量召回 | `pg_data` |
| `redis` | 是 | token、限流、due queue | `redis_data` |
| `minio` | 是 | 图片/附件对象存储 | `minio_data` |
| `backend` | 是 | Spring Boot API | 无 |
| `frontend` | 是 | Nginx 托管静态资源并反代 `/api` | 无 |
| `ollama` | 可选 | 本地 LLM / embeddings | `ollama_data` |
| `prometheus` | 可选 | 抓取 `/actuator/prometheus` | `prom_data` |

一个足够落地的最小 Compose 如下：

```yaml
services:
  postgres:
    image: pgvector/pgvector:pg16
    environment:
      POSTGRES_DB: iqpa
      POSTGRES_USER: iqpa
      POSTGRES_PASSWORD: iqpa
    ports:
      - "5432:5432"
    volumes:
      - pg_data:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U iqpa -d iqpa"]
      interval: 5s
      timeout: 3s
      retries: 10

  redis:
    image: redis:7
    ports:
      - "6379:6379"
    volumes:
      - redis_data:/data
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 5s
      timeout: 3s
      retries: 10

  minio:
    image: minio/minio
    command: server /data --console-address ":9001"
    environment:
      MINIO_ROOT_USER: minioadmin
      MINIO_ROOT_PASSWORD: minioadmin
    ports:
      - "9000:9000"
      - "9001:9001"
    volumes:
      - minio_data:/data

  backend:
    build: ./backend
    depends_on:
      postgres:
        condition: service_healthy
      redis:
        condition: service_healthy
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/iqpa
      SPRING_DATASOURCE_USERNAME: iqpa
      SPRING_DATASOURCE_PASSWORD: iqpa
      SPRING_DATA_REDIS_HOST: redis
      APP_STORAGE_ENDPOINT: http://minio:9000
      APP_STORAGE_ACCESS_KEY: minioadmin
      APP_STORAGE_SECRET_KEY: minioadmin
      APP_STORAGE_BUCKET: iqpa
      JWT_ISSUER: iqpa
      JWT_ACCESS_TTL: PT15M
      JWT_REFRESH_TTL: P30D
    ports:
      - "8080:8080"

  frontend:
    build: ./frontend
    depends_on:
      - backend
    ports:
      - "80:80"

volumes:
  pg_data:
  redis_data:
  minio_data:
```

最小 Dockerfile 也建议保持朴素，不要一开始就玩 CNB 或原生镜像：

```dockerfile
# backend/Dockerfile
FROM eclipse-temurin:17-jdk AS build
WORKDIR /app
COPY . .
RUN ./mvnw -q -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
ENTRYPOINT ["java","-jar","/app/app.jar"]
```

```dockerfile
# frontend/Dockerfile
FROM node:22-alpine AS build
WORKDIR /app
COPY . .
RUN npm ci && npm run build

FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
```

```nginx
server {
  listen 80;
  server_name _;
  root /usr/share/nginx/html;
  index index.html;

  location /api/ {
    proxy_pass http://backend:8080/api/;
    proxy_set_header Host $host;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
  }

  location / {
    try_files $uri $uri/ /index.html;
  }
}
```

这套 Compose / Dockerfile 设计和官方建议是一致的：Compose 负责多容器、网络和卷，`healthcheck` 负责就绪检测，Vite 产物由 Nginx 直接提供静态服务。后续如果你想把本地开发再做舒服一点，Spring Boot 还提供了面向开发期的 Docker Compose 与 Testcontainers 支持。citeturn10search21turn10search2turn10search1turn16search2turn16search6

测试与 CI 建议用一套非常标准的组合：后端用 `@SpringBootTest` + Testcontainers 做 PostgreSQL/Redis/MinIO 集成测试；前端用 **Vitest + Vue Test Utils** 做 store / component 测试，再用 **Playwright** 覆盖登录、上传、导入、练习这四条关键 E2E 路径；CI 则用 GitHub Actions 在 PR 上自动执行构建、测试，主分支再执行镜像构建与发布。GitHub Actions 官方本身就支持构建测试流水线、矩阵任务和发布 Docker 镜像。citeturn16search1turn16search5turn23search1turn23search2turn23search8turn22search0turn22search2turn22search10

下面这组 Prompt 可以直接喂给 Coding Agent，先把主体搭起来。

```text
你是 backend Coding Agent。请在 backend/ 目录实现一个 Java 17 + Spring Boot 3.5.x + Maven 项目，目标项目名为 iqpa。
必须满足：
1. 包结构：common, auth, topic, source, question, practice, ai, storage, config。
2. 使用 PostgreSQL + Redis + MinIO 配置占位。
3. 使用 Spring Security，支持 JWT access token + refresh token rotation。
4. API 仅先实现：
   - POST /api/auth/register
   - POST /api/auth/login
   - POST /api/auth/refresh
   - POST /api/auth/logout
   - GET /api/auth/me
   - GET /api/topics/tree
   - POST /api/documents/imports/text
   - GET /api/import-jobs/{jobId}
   - GET /api/practice/next
   - POST /api/practice/review
5. 统一响应体 Result<T>，统一异常处理，Flyway 初始化表结构。
6. 生成最小可跑通代码，不要空接口，不要伪代码。
7. 先用本地 TaskExecutor 做后台导入任务，保留 ImportDispatcher 接口，后续可替换为 Redis Stream。
输出：
- 完整文件树
- 所有新增文件内容
- 启动说明
```

```text
你是 frontend Coding Agent。请在 frontend/ 目录实现一个 Vue 3 + Vite + Pinia + Element Plus 项目。
必须满足：
1. 路由：
   - /login
   - /
   - /upload
2. 首页布局：
   - 左侧为主题树（el-tree）
   - 中间为题卡（el-card）
   - 默认只显示题面
   - 点击“显示答案”后展示答案、自评分按钮、下一题
3. 上传页：
   - 支持粘贴 markdown 文本
   - 支持上传 .md 文件
   - 预留 .zip 文件入口
   - 预览使用 md-editor-v3，只读预览即可
4. Pinia store：
   - authStore
   - topicStore
   - practiceStore
   - uploadStore
5. axios 封装：
   - access token 放内存
   - 401 时自动尝试 refresh
6. 所有 API 调用和页面骨架要可运行，不要伪代码。
输出：
- 完整文件树
- 所有新增文件内容
- 本地启动说明
```

```text
你是 infra Coding Agent。请根据以下约束生成最小部署资产：
1. docker-compose.yml，包含 postgres、redis、minio、backend、frontend
2. backend Dockerfile
3. frontend Dockerfile
4. nginx.conf
5. .env.example
要求：
- backend 等待 postgres 和 redis 健康检查通过再启动
- frontend 通过 Nginx 同源反代 /api
- 所有卷使用 named volumes
- 配置项使用环境变量，不硬编码生产密钥
输出完整文件内容，并标注每个文件路径
```

如果你把这份报告直接交给 Coding Agent，最先应该让它完成的并不是“LLM 判重”，而是 **登录、导入、题卡、评分、下一题** 这条主路径。因为只要这一条链路能跑，你就已经拥有一个可以演示、可以继续加亮点、也足够适合面试讲解的 Spring Boot + Vue3 全栈项目。引用参考仓库时，你可以明确说：我借鉴的是它的 **Spring AI 工程组织和基础设施思路**，但把功能焦点收缩到了“可持续导入 Markdown 题库并驱动个人间隔复习”的单用户产品。这样项目边界会非常清楚，也更符合“小而美、个人使用、易于重构”的目标。citeturn17search3turn17search0turn29search1