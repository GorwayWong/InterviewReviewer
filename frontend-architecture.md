# InterReview 前端架构设计

## 1. 背景

InterReview 当前后端是一个 Spring Boot 单体应用，已经实现了认证、主题树、Markdown 文本导入、导入任务查询、图片上传、练习取题与复习评分等接口。

前端目标是构建一个基于 **Vue 3 + Vite + TypeScript + Pinia + Vue Router + Element Plus** 的单页应用，优先跑通核心闭环：

```text
登录 -> 导入 Markdown -> 生成复习卡片 -> 取下一题 -> 显示答案 -> 自评分 -> 下一题
```

这版架构以当前后端能力为边界，先实现可用 MVP，再为题库管理、导入历史、统计面板等扩展预留模块位置。

## 2. 后端契约概览

后端统一响应格式：

```ts
export interface ApiResult<T> {
  code: number
  message: string
  data: T
  traceId: string
}
```

约定：

- `code === 0` 表示业务成功。
- `code !== 0` 表示业务失败，前端统一转换为 `ApiError`。
- `traceId` 用于错误提示详情和问题排查。
- HTTP 401 触发 access token refresh。

当前可用接口：

| 领域 | 方法 | 路径 | 用途 |
| --- | --- | --- | --- |
| Auth | `POST` | `/api/auth/register` | 注册 |
| Auth | `POST` | `/api/auth/login` | 登录，返回 access token，并写入 refresh cookie |
| Auth | `POST` | `/api/auth/refresh` | 依赖 HttpOnly refresh cookie 换取新 access token |
| Auth | `POST` | `/api/auth/logout` | 退出登录并清除 refresh cookie |
| Auth | `GET` | `/api/auth/me` | 获取当前用户 |
| Topic | `GET` | `/api/topics/tree` | 获取主题树 |
| Import | `POST` | `/api/documents/imports/text` | 提交 Markdown 文本导入任务 |
| Import | `GET` | `/api/import-jobs/{jobId}` | 查询导入任务状态 |
| Asset | `POST` | `/api/assets/images` | 上传图片 |
| Practice | `GET` | `/api/practice/next` | 获取下一张复习卡片 |
| Practice | `POST` | `/api/practice/review` | 提交记忆评分 |

认证适配：

- access token 放在 `Authorization: Bearer <token>` 请求头。
- refresh token 由后端写入 HttpOnly cookie，前端不可直接读取。
- axios 需要配置 `withCredentials: true`。
- 开发期推荐使用 Vite dev proxy，把 `/api` 代理到 `http://localhost:8080`，避免跨域 cookie 调试问题。

## 3. 总体架构

```mermaid
flowchart LR
  UI["Vue 3 SPA"] --> Router["Vue Router"]
  UI --> Store["Pinia Stores"]
  UI --> Components["Element Plus + App Components"]
  Store --> API["Typed API Clients"]
  Components --> API
  API --> HTTP["Axios HTTP Client"]
  HTTP --> Backend["Spring Boot /api"]
```

分层原则：

- `pages/` 负责路由页面编排，不直接写复杂请求细节。
- `components/` 负责可复用 UI，不持有跨页面业务状态。
- `stores/` 负责页面级和业务级状态。
- `api/` 负责后端接口封装、类型化请求和统一解包。
- `types/` 负责接口 DTO、枚举、通用类型。
- `composables/` 负责轮询、请求状态、Markdown 渲染等可复用逻辑。

## 4. 推荐技术栈

| 领域 | 选型 | 说明 |
| --- | --- | --- |
| 构建 | Vite | 快速开发服务器和生产构建 |
| 框架 | Vue 3 | 使用 Composition API 与 `<script setup>` |
| 语言 | TypeScript | 约束接口 DTO 与 store 状态 |
| 路由 | Vue Router | 登录守卫、布局切换、页面路由 |
| 状态 | Pinia | 按业务域拆分 store |
| UI | Element Plus | 表单、树、卡片、布局、上传、进度、消息 |
| 请求 | Axios | 拦截器、refresh 队列、统一错误处理 |
| Markdown | markdown-it + DOMPurify + KaTeX | 题面、答案、导入预览渲染 |
| 测试 | Vitest + Vue Test Utils + Playwright | 单测和关键链路 E2E |

## 5. 项目目录结构

```text
frontend/
  index.html
  package.json
  tsconfig.json
  vite.config.ts
  src/
    app/
      App.vue
      main.ts
      providers/
        element-plus.ts
        pinia.ts
        router.ts
    router/
      routes.ts
      guards.ts
    api/
      http.ts
      auth.api.ts
      topic.api.ts
      import.api.ts
      practice.api.ts
      asset.api.ts
    stores/
      auth.store.ts
      topic.store.ts
      practice.store.ts
      import.store.ts
    pages/
      auth/
        LoginPage.vue
        RegisterPage.vue
      practice/
        PracticePage.vue
      upload/
        UploadPage.vue
    layouts/
      AppLayout.vue
      AuthLayout.vue
    components/
      markdown/
        MarkdownRenderer.vue
      topic/
        TopicTree.vue
      practice/
        ReviewCard.vue
        GradeButtons.vue
      upload/
        ImportJobProgress.vue
    composables/
      usePolling.ts
      useRequestStatus.ts
      useMarkdownPreview.ts
    types/
      api.ts
      auth.ts
      topic.ts
      practice.ts
      import.ts
      enums.ts
    utils/
      constants.ts
      datetime.ts
      error.ts
```

## 6. 路由设计

初始路由：

| 路径 | 布局 | 页面 | 是否需要登录 |
| --- | --- | --- | --- |
| `/login` | `AuthLayout` | `LoginPage` | 否 |
| `/register` | `AuthLayout` | `RegisterPage` | 否 |
| `/` | `AppLayout` | `PracticePage` | 是 |
| `/upload` | `AppLayout` | `UploadPage` | 是 |

路由守卫行为：

1. 如果路由需要登录且 `authStore.isAuthenticated` 为 false，先尝试 `authStore.refresh()`。
2. 如果 refresh 成功，继续导航。
3. 如果 refresh 失败，跳转到 `/login`。
4. 如果用户已登录却访问 `/login` 或 `/register`，跳转到 `/`。

## 7. API 层设计

### 7.1 `api/http.ts`

职责：

- 创建唯一 axios 实例。
- 将 `baseURL` 设置为 `import.meta.env.VITE_API_BASE || "/api"`。
- 开启 `withCredentials`。
- 从 `authStore.accessToken` 注入 `Authorization`。
- 统一解包 `ApiResult<T>`。
- 将后端错误转换成一致的前端错误类型。
- 遇到 401 时，执行一次共享 refresh 请求，并重放等待中的请求。
- 如果 refresh 失败，清空认证状态并跳转到 `/login`。

建议错误类型：

```ts
export class ApiError extends Error {
  constructor(
    message: string,
    public readonly code?: number,
    public readonly traceId?: string,
    public readonly status?: number,
  ) {
    super(message)
  }
}
```

### 7.2 业务 API 文件

`auth.api.ts`:

- `register(payload)`
- `login(payload)`
- `refresh()`
- `logout()`
- `me()`

`topic.api.ts`:

- `getTopicTree()`

`import.api.ts`:

- `importText(payload)`
- `getImportJob(jobId)`

`asset.api.ts`:

- `uploadImage(file)`

`practice.api.ts`:

- `getNextCard(params)`
- `review(payload)`

## 8. Pinia Store 设计

### 8.1 `auth.store.ts`

状态：

- `user`
- `accessToken`
- `expiresAt`
- `refreshing`

派生状态：

- `isAuthenticated`

动作：

- `login(email, password)`
- `register(payload)`
- `refresh()`
- `loadMe()`
- `logout()`
- `setSession(loginResponse)`
- `clearSession()`

存储策略：

- access token should stay in memory by default.
- 不要把 refresh token 存入前端 storage。
- 浏览器刷新后调用 `/api/auth/refresh` 重建会话。

### 8.2 `topic.store.ts`

状态：

- `tree`
- `selectedTopicIds`
- `loading`

动作：

- `loadTree()`
- `setSelectedTopicIds(ids)`
- `clearSelected()`

### 8.3 `practice.store.ts`

状态：

- `current`
- `answerVisible`
- `startedAt`
- `loading`
- `submitting`
- `includeNew`

动作：

- `fetchNext()`
- `showAnswer()`
- `review(memoryGrade)`
- `resetCurrent()`

支持的记忆评分：

```ts
export type MemoryGrade = "FORGOT" | "VAGUE" | "REMEMBERED"
```

### 8.4 `import.store.ts`

状态：

- `title`
- `markdown`
- `currentJob`
- `polling`
- `submitting`

动作：

- `importText()`
- `loadJob(jobId)`
- `startPolling(jobId)`
- `stopPolling()`
- `resetDraft()`

支持的导入状态：

```ts
export type ImportStatus = "PENDING" | "PROCESSING" | "COMPLETED" | "FAILED"
```

## 9. 页面设计

### 9.1 登录页

Element Plus 组件：

- `el-form`
- `el-input`
- `el-button`
- `el-alert`

行为：

- 校验邮箱和密码。
- 调用 `authStore.login`。
- 登录成功后跳转到 `/`。
- 提供到 `/register` 的注册链接。

### 9.2 练习页

布局：

- 左侧栏：主题树。
- 主区域：复习卡片。
- 顶部工具区：是否包含新题、刷新按钮、上传入口。

核心交互：

1. 页面加载时调用 `topicStore.loadTree()` 和 `practiceStore.fetchNext()`。
2. 用户在 `TopicTree` 中选择主题。
3. `practiceStore.fetchNext()` 请求 `/api/practice/next`。
4. 卡片初始只展示题面。
5. 用户点击“显示答案”。
6. 答案区和评分按钮出现。
7. 用户选择 `FORGOT`、`VAGUE` 或 `REMEMBERED`。
8. store 计算 `responseMs`，调用 `/api/practice/review`，然后继续获取下一张卡片。

空状态：

- 暂无可练习卡片。
- 当前未选择主题。
- 引导用户先导入 Markdown。

### 9.3 上传页

布局：

- 标题输入框。
- Markdown 编辑器或文本框。
- 只读预览区。
- 导入按钮。
- 导入任务进度面板。

第一版支持：

- 粘贴 Markdown 文本。
- 上传 `.md` 文件，并在浏览器中读取为文本。
- 调用 `/api/documents/imports/text`。
- 轮询 `/api/import-jobs/{jobId}`，直到状态为 `COMPLETED` 或 `FAILED`。

预留能力：

- `.zip` 包导入。
- 导入历史。
- 文档列表。

### 9.4 Markdown 渲染

`MarkdownRenderer.vue` 应复用于：

- 练习题面。
- 练习答案。
- 上传预览。

渲染策略：

- 使用 `markdown-it`，并关闭原始 HTML。
- 使用 KaTeX 插件渲染公式。
- 使用 DOMPurify 清洗渲染后的 HTML。
- 为代码块、表格、引用、图片和公式补充统一样式。
- 图片需要响应式展示，并限制在容器宽度内。

## 10. Element Plus 使用规范

优先使用 Element Plus 搭建应用型界面，避免从零实现通用控件：

- `el-container`、`el-aside`、`el-main` 用于应用布局。
- `el-menu` 或图标按钮用于导航。
- `el-tree` 用于主题树。
- `el-card` 用于复习卡片。
- `el-form` 用于登录表单和上传元数据。
- `el-upload` 用于图片或 Markdown 文件上传。
- `el-progress` 用于导入任务进度。
- `ElMessage` 用于轻量反馈。
- `ElMessageBox` 仅用于破坏性操作确认。

全局配置：

- 使用 `el-config-provider`。
- 配置消息最大显示数量。
- 使用统一尺寸，例如 `default` 或 `small`。

## 11. 开发期代理

`vite.config.ts` should proxy backend requests:

```ts
server: {
  proxy: {
    "/api": {
      target: "http://localhost:8080",
      changeOrigin: true,
    },
  },
}
```

前端环境变量：

```text
VITE_API_BASE=/api
```

This keeps browser requests same-origin during local development from the frontend perspective, and makes refresh cookie behavior much simpler.

## 12. 生产部署

推荐生产形态：

```mermaid
flowchart LR
  Browser --> Nginx["Nginx"]
  Nginx --> Static["Vite static files"]
  Nginx --> API["/api -> Spring Boot backend"]
```

Nginx 应该：

- serve Vite build output for `/`.
- reverse proxy `/api` to backend.
- keep frontend and backend under the same origin.
- preserve `Authorization`, `Cookie`, `Set-Cookie`, `X-Forwarded-For`, `X-Forwarded-Proto`.

## 13. 安全注意事项

认证：

- access token 保持在内存中。
- 不要在前端 storage 中手动保存 refresh token。
- 使用 `withCredentials: true`。
- 集中处理退出登录和会话清理。

Markdown：

- 在 Markdown 解析器中禁用原始 HTML。
- 清洗渲染后的 HTML。
- 限制 URL 协议为安全协议。
- 图片渲染要响应式适配容器。

上传：

- 前端在上传前检查文件大小和扩展名。
- 后端仍然是最终校验来源。
- 当前后端图片大小限制为 8 MB。

错误处理：

- 展示用户友好的错误信息。
- 在详情或控制台中保留 `traceId`，方便排查。
- 对 401 refresh 失败场景跳转到 `/login`。

## 14. 后端后续补充接口

当前后端已经能支撑 MVP 练习闭环，但更完整的前端体验后续还需要补充这些接口：

| 需求 | 建议接口 |
| --- | --- |
| 导入历史 | `GET /api/import-jobs` |
| 文档列表 | `GET /api/documents` |
| 题目搜索 | `GET /api/questions/search` |
| 题目详情 | `GET /api/questions/{id}` |
| 题目编辑 | `PATCH /api/questions/{id}` |
| 题目删除 | `DELETE /api/questions/{id}` |
| 练习统计 | `GET /api/practice/stats` |
| 文件导入 | `POST /api/documents/imports/file` |
| 预签名上传 | `POST /api/assets/images/presign` |

## 15. 实施计划

### 阶段 1：应用外壳与认证

- 在 `frontend/` 创建 Vite Vue TypeScript 项目。
- 引入 Vue Router、Pinia、Element Plus 和 Axios。
- 实现 `http.ts`。
- 实现 auth API 和 auth store。
- 构建登录页和注册页。
- 添加路由守卫。

### 阶段 2：练习链路

- 实现 topic API 和 topic store。
- 实现 practice API 和 practice store。
- 构建应用布局。
- 构建主题树侧边栏。
- 构建复习卡片和评分按钮。
- 跑通 `GET /api/practice/next` 和 `POST /api/practice/review`。

### 阶段 3：Markdown 导入

- 实现 import API 和 import store。
- 构建上传页。
- 支持粘贴 Markdown。
- 支持在浏览器中读取 `.md` 文件。
- 轮询导入任务进度。
- 导入完成后跳转或提示用户进入练习页。

### 阶段 4：Markdown 渲染

- 添加共享 `MarkdownRenderer`。
- 将它应用到练习卡片和上传预览。
- 增加 DOMPurify 和 KaTeX 支持。
- 优化表格、代码块和图片样式。

### 阶段 5：质量保障与部署

- 为 store 和 API 工具补 Vitest 测试。
- 用 Playwright 覆盖登录、上传、练习这几条基础链路。
- 开始部署工作时补 frontend Dockerfile 和 Nginx 配置。

## 16. MVP 验收标准

第一版前端满足以下条件即可视为可用：

- 用户可以注册并登录。
- 页面刷新后 refresh token 流程可以恢复会话。
- 用户可以粘贴 Markdown 并提交导入。
- 导入进度可见，直到任务完成或失败。
- 用户可以进入练习页并获取一张卡片。
- 卡片初始只展示题面。
- 点击显示答案后才展示答案。
- 用户可以提交 `FORGOT`、`VAGUE`、`REMEMBERED` 中的一种评分。
- 评分后自动加载下一张卡片。
- 401 和后端业务错误能够被友好处理。
