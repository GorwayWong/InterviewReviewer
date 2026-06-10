# InterReview AI 模块详解

> 本文档讲解后端 AI 模块的完整架构：如何用 LLM 从 Markdown 笔记中提取题目、如何用 Embedding 做语义去重、如何用 LLM 裁决是否合并相似题。

---

## 目录

- [1. AI 模块解决什么问题](#1-ai-模块解决什么问题)
- [2. 模块架构：13 个文件各司其职](#2-模块架构13-个文件各司其职)
- [3. 导入流程中的 AI 调用全景](#3-导入流程中的-ai-调用全景)
- [4. 抽题：AI 提取 + 规则兜底](#4-抽题ai-提取--规则兜底)
  - [4.1 DeepSeekQuestionExtractionService](#41-deepseekquestionextractionservice)
  - [4.2 RuleBasedQuestionExtractor（规则兜底）](#42-rulebasedquestionextractor规则兜底)
  - [4.3 抽题 System Prompt 详解](#43-抽题-system-prompt-详解)
- [5. Embedding：文本向量化](#5-embedding文本向量化)
  - [5.1 为什么需要 Embedding](#51-为什么需要-embedding)
  - [5.2 HttpEmbeddingClient](#52-httpembeddingclient)
  - [5.3 向量存入 pgvector 后的用途](#53-向量存入-pgvector-后的用途)
- [6. 语义合并裁决：QuestionMergeDecisionService](#6-语义合并裁决questionmergedecisionservice)
  - [6.1 为什么向量召回不够，还需要 LLM 裁决](#61-为什么向量召回不够还需要-llm-裁决)
  - [6.2 裁决流程](#62-裁决流程)
- [7. 基础设施层](#7-基础设施层)
  - [7.1 AiHttpClient：HTTP 调用封装](#71-aihttpclienthttp-调用封装)
  - [7.2 AiResultCache：Redis 结果缓存](#72-airesultcacheredis-结果缓存)
  - [7.3 AiCallLog：调用审计](#73-aicalllog调用审计)
- [8. 配置说明](#8-配置说明)
- [9. 扩展指南：接入新的 LLM 供应商](#9-扩展指南接入新的-llm-供应商)

---

## 1. AI 模块解决什么问题

用户导入一份 Markdown 笔记（比如「Java 面试题整理.md」），后端需要做三件事：

| 步骤 | 问题 | AI 的角色 |
|------|------|-----------|
| **抽题** | 笔记是一整篇 Markdown，怎么拆成独立的题卡？ | LLM 识别题面、答案、主题标签 |
| **去重** | 新的题可能和已有题重复，怎么发现？ | Embedding 把题面转成向量，用 pgvector 余弦距离召回相似题 |
| **合并裁决** | 两题向量接近，但语义到底一样吗？ | LLM 判断「本质相同的题合并，考点不同的保持独立」 |

---

## 2. 模块架构：13 个文件各司其职

```
ai/
│
│  ═══ 接口（可插拔的抽象层）═══
├── ChatModelClient.java             — 聊天模型接口（chatJson）
├── QuestionExtractionService.java   — 抽题接口（extract）
├── EmbeddingClient.java             — Embedding 接口（embed）
│
│  ═══ 接口实现 ═══
├── DeepSeekChatModelClient.java     — ChatModelClient 的唯一实现（OpenAI 兼容格式）
├── DeepSeekQuestionExtractionService.java — 抽题主流程（AI 优先 → 规则兜底 → 缓存）
├── RuleBasedQuestionExtractor.java  — 不依赖 LLM 的规则抽题器（兜底）
├── HttpEmbeddingClient.java         — EmbeddingClient 实现（调用硅基流动 API）
│
│  ═══ 语义合并 ═══
├── QuestionMergeDecisionService.java — LLM 裁决是否合并新题与相似题
├── MergeDecision.java               — 枚举：MERGE / KEEP_SEPARATE
├── QuestionMergeDecision.java        — 裁决结果（decision + targetQuestionId + confidence + reason）
│
│  ═══ 基础设施 ═══
├── AiHttpClient.java                — HTTP 调用封装（RestClient 缓存、Bearer 鉴权、重试）
├── AiResultCache.java               — Redis 缓存（抽题/Embedding/合并裁决结果）
├── AiCallLog.java                   — 数据库审计日志
├── AiCallLogRepository.java         — 审计日志 Repository
│
│  ═══ 数据模型 ═══
├── QuestionCard.java                — 抽出的题卡（stemMd + answerMd + topics + difficultyLabel）
├── QuestionExtractionResult.java     — 抽题结果（题卡列表 + 降级警告）
└── package-info.java
```

### 各类之间的调用关系

```
ImportService （导入流程编排器）
  │
  ├── DeepSeekQuestionExtractionService （首选抽题器）
  │     ├── → ChatModelClient.chatJson()        → DeepSeekChatModelClient → AiHttpClient → DeepSeek API
  │     ├── → AiResultCache.getExtraction()      （Redis 缓存）
  │     ├── → RedisRateLimitService.isAllowed()  （限流）
  │     ├── → RuleBasedQuestionExtractor         （AI 不可用时降级）
  │     └── → AiCallLogRepository                （审计日志）
  │
  ├── HttpEmbeddingClient （题面向量化）
  │     ├── → AiHttpClient                       → 硅基流动 Embedding API
  │     ├── → AiResultCache                       （Redis 缓存）
  │     └── → RedisRateLimitService               （限流）
  │
  └── QuestionMergeDecisionService （语义合并裁决）
        ├── → ChatModelClient.chatJson()           → DeepSeekChatModelClient → DeepSeek API
        └── → AiResultCache                         （Redis 缓存）
```

---

## 3. 导入流程中的 AI 调用全景

下面是一个 Markdown 片段从进入 `ImportService.process()` 到最终产生题目的完整 AI 调用链。

> 注意：所有 AI 调用都在数据库事务外执行，避免网络等待期间持有数据库连接。

```mermaid
sequenceDiagram
    participant IS as ImportService
    participant DS as DeepSeekQuestion<br/>ExtractionService
    participant DC as DeepSeek<br/>ChatModelClient
    participant AH as AiHttpClient
    participant API as DeepSeek API
    participant RB as RuleBased<br/>QuestionExtractor
    participant EM as HttpEmbeddingClient
    participant EMAPI as 硅基流动<br/>Embedding API
    participant MD as QuestionMerge<br/>DecisionService
    participant PG as pgvector

    IS->>DS: extract(segmentMarkdown)
    
    Note over DS: ① 先查 Redis 缓存
    DS->>DS: aiResultCache.getExtraction()
    alt 缓存命中
        DS-->>IS: 返回缓存结果
    end
    
    Note over DS: ② AI 不可用 → 直接降级
    alt !chatModelClient.isConfigured()
        DS->>RB: extract(markdown)
        RB-->>DS: 规则抽题结果
        DS-->>IS: 返回 + warning="AI_DISABLED"
    end
    
    Note over DS: ③ 限流检查
    alt rateLimit exceeded
        DS->>RB: extract(markdown)
        DS-->>IS: 返回 + warning="AI_RATE_LIMITED"
    end
    
    Note over DS: ④ 调 DeepSeek
    DS->>DC: chatJson(systemPrompt, userPrompt)
    DC->>AH: postJson(baseUrl, /chat/completions, apiKey, body)
    AH->>API: POST /chat/completions
    API-->>AH: { choices: [{ message: { content: "{\"questions\":[...]}" } }] }
    AH-->>DC: response
    DC-->>DS: JSON content string
    
    Note over DS: ⑤ 解析 JSON → 失败则规则兜底
    alt JSON 解析成功 + questions 非空
        DS->>DS: parseCards(content)
        DS->>DS: aiResultCache.putExtraction()
    else 解析失败或空
        DS->>RB: extract(markdown)
    end
    
    DS-->>IS: QuestionExtractionResult(questions + warning)

    Note over IS: ⑥ 对每个新题做 Embedding + 向量去重
    loop 每个 QuestionCard
        IS->>EM: embed(stemMd)
        alt embedding enabled
            EM->>AH: postJson(...)
            AH->>EMAPI: POST /embeddings
            EMAPI-->>AH: { data: [{ embedding: [0.1, 0.2, ...] }] }
            AH-->>EM: vector
            EM-->>IS: EmbeddingResult(vector)
        else not configured
            EM-->>IS: Optional.empty()
        end
        
        IS->>PG: findNearest(userId, vector, topK, maxDistance)
        PG-->>IS: [SimilarQuestionCandidate]
        
        alt 有候选
            IS->>MD: decide(newQuestion, candidates)
            MD->>DC: chatJson(mergeSystemPrompt, mergeUserPrompt)
            DC->>API: POST /chat/completions
            API-->>DC: { choices: [...] }
            DC-->>MD: JSON content
            MD-->>IS: QuestionMergeDecision(MERGE, targetId, confidence=0.9)
        else 无候选
            Note over IS: 新建题目
        end
    end
```

---

## 4. 抽题：AI 提取 + 规则兜底

### 4.1 DeepSeekQuestionExtractionService

`DeepSeekQuestionExtractionService` 是整个 AI 模块最重要的服务——它负责把一段 Markdown 变成结构化题卡。

#### 抽取流程（5 步降级策略）

```
① 缓存检查        — aiResultCache.getExtraction(model, segmentMd)
                   命中 → 直接返回（同一段落不重复调 AI）
                   
② 配置检查        — !chatModelClient.isConfigured()
                   AI 未配置 → 规则兜底 + warning="AI_DISABLED"
                   
③ 限流检查        — !rateLimitService.isAllowed("ai:extraction:...")
                   超过配额 → 规则兜底 + warning="AI_RATE_LIMITED"
                   
④ 调用 DeepSeek   — chatModelClient.chatJson(systemPrompt, userPrompt)
                   网络错误/超时 → 规则兜底 + warning="AI_FALLBACK"
                   
⑤ JSON 解析       — parseCards(content)
                   AI 返回空/解析失败 → 规则兜底
                   AI 返回有效题卡 → 入库 + 写入缓存
```

#### 为什么需要降级策略

AI 服务不是 100% 可靠：
- API Key 未配置（本地开发环境）
- 网络故障（DeepSeek 服务宕机）
- 限流（免费额度耗尽）
- 返回格式异常（模型输出了非 JSON）

降级策略保证即使 DeepSeek 不可用，导入流程也不会失败——用规则提取的结果虽然不如 AI 精准，但至少用户能得到可用的题卡。

### 4.2 RuleBasedQuestionExtractor（规则兜底）

不依赖任何外部服务，纯本地代码解析 Markdown。

#### 支持两种模式

**模式一：Q&A 格式识别**

```
Q: Java 中 HashMap 和 TreeMap 的区别是什么？
A: HashMap 基于哈希表，O(1) 查找；TreeMap 基于红黑树，O(log n) 查找。
```

识别规则：
| 前缀 | 解析为 |
|------|--------|
| `Q:` / `Q：` / `问题:` / `题目:` | 题面开始 |
| `A:` / `A：` / `答案:` / `解析:` | 答案开始 |
| 无前缀的行，跟在 Q 后面 → 题面；跟在 A 后面 → 答案 |

**模式二：整段当作一道题**

如果没有任何 Q&A 格式，把整个片段当作「需要补答案」的题卡，用户可以在练习页手动编辑。

#### 主题推断

规则抽题器的主题是关键词匹配的，不像 AI 能理解语义：

| 关键词 | 推断主题 |
|--------|----------|
| `spring` | Spring |
| `redis` | Redis |
| `sql` / `mysql` / `postgres` / `数据库` | 数据库 |
| `http` / `tcp` / `网络` | 网络 |
| `java` 或以上都不匹配 | Java（默认） |

### 4.3 抽题 System Prompt 详解

```text
你是面试题导入清洗器。你必须输出 json，不要输出解释性文本。
JSON schema:
{
  "questions": [
    {
      "stemMd": "Markdown 题面",
      "answerMd": "Markdown 答案，没有答案则为空字符串",
      "topics": ["Java"],
      "difficultyLabel": "easy|medium|hard|unknown",
      "needsAnswer": true
    }
  ]
}
约束：
- 不补造事实。           ← 严防幻觉：AI 不能编造答案
- 保留代码块、LaTeX、图片链接。  ← 技术面试题的代码块和公式不能丢失
- topics 只能从 Java、Spring、数据库、Redis、网络、算法、系统设计 中选择。
- 如果片段没有题目，questions 返回空数组。
```

---

## 5. Embedding：文本向量化

### 5.1 为什么需要 Embedding

精确去重只靠 canonical key（题面的 SHA-256）——它只能发现**完全一样**的题。以下情况会被 canoncial key 判为不同题：

```
已有题："请解释 Java 中 HashMap 的工作原理"
新题：  "HashMap 在 Java 中是如何工作的？请详细说明"
```

这两道题本质相同，但 SHA-256 不同。Embedding 能识别语义接近的题。

### 5.2 HttpEmbeddingClient

当前使用硅基流动（SiliconFlow）的 BAAI/bge-m3 模型做 Embedding。

```
POST https://api.siliconflow.cn/v1/embeddings
Authorization: Bearer sk-xxx
{ "model": "BAAI/bge-m3", "input": "请解释 Java 中 HashMap 的工作原理" }

→ { "data": [{ "embedding": [0.012, -0.034, 0.056, ...] }] }
```

#### 关键设计

| 设计 | 说明 |
|------|------|
| **维度校验** | 配置的 dimension 必须与 API 返回一致。不一致时**抛异常**（不是降级）——向量维度错误会导致 pgvector 数据写坏。 |
| **Embedding 缓存** | 同一输入的 Embedding 结果缓存在 Redis，同一段落重复导入不消耗 API。 |
| **Embedding 是可选增强** | 未配置或限流时 ImportService 照常导入，只是不进行语义去重。 |

### 5.3 向量存入 pgvector 后的用途

```
question_embedding 表
├── question_id    — 题目 UUID
├── embedding      — pgvector 类型的 1024 维向量
├── provider       — "external"
└── model          — "BAAI/bge-m3"
```

数据库里支持余弦距离查询：

```sql
-- 找与给定向量距离 <= 0.28 的题（距离越小越相似）
SELECT q.id, q.stem_md, qe.embedding <=> '[...]'::vector AS distance
FROM question q
JOIN question_embedding qe ON qe.question_id = q.id
WHERE q.user_id = ?
  AND qe.embedding <=> '[...]'::vector <= 0.28
ORDER BY qe.embedding <=> '[...]'::vector
LIMIT 5
```

---

## 6. 语义合并裁决：QuestionMergeDecisionService

### 6.1 为什么向量召回不够，还需要 LLM 裁决

向量距离只能说明「题面在语义空间里比较近」，但**不能直接等于同一道题**：

```
已有题："请解释 ACID 的含义"（数据库事务题目）
新题：  "数据库事务的 ACID 特性是什么"（数据库事务题目）
        → 向量距离 0.12，确实相似，判为 MERGE ✅

已有题："HashMap 的 put 方法时间复杂度是什么"（Java 题目）
新题：  "HashMap 的底层实现原理是什么"（Java 题目，但考点不同）
        → 向量距离 0.15，也相似，但一个是复杂度一个是原理，
           不应该合并！判为 KEEP_SEPARATE ✅
```

向量只能给出「可能相似」的候选，最终是否合并需要 LLM 判断语义。

### 6.2 裁决流程

```
① 遍历候选（按向量距离从小到大排序）

② 对每个候选调 decideOne(newQuestion, candidate)：
   → 先查 Redis 缓存（canonical key + candidateId 做 key）
   → 命中 → 直接用
   → 未命中 → 调 DeepSeek 判断
   
③ LLM 返回 { "decision": "MERGE|KEEP_SEPARATE", "confidence": 0.9, "reason": "考点一致，只是措辞不同" }

④ 如果 MERGE + confidence >= 0.75 → 返回 targetQuestionId（ImportService 会把新题合并到已有题上）

⑤ 如果 KEEP_SEPARATE 或 confidence < 0.75 → 继续下一个候选

⑥ 所有候选都不满足 → 返回 keepSeparate → 新建题目
```

#### 裁决 System Prompt

```text
你是面试题合并裁判。你必须输出 json，不要输出解释性文本。
你要判断 new_question 和 candidate_question 是否应合并为同一张题卡。
合并标准：
- 问题本质一致，只是措辞、顺序、标题包装、代码版本差异，可以 MERGE。
- 考点不同、答案边界不同、一个是另一个的延伸题，不可以合并。
输出 JSON:
{"decision":"MERGE|KEEP_SEPARATE","confidence":0.0,"reason":"简短原因"}
```

**为什么 confidence >= 0.75 才让合并？**

宁可多一张重复题，也不能误把「考点相似但不同的题」合并为一道。0.75 是经验阈值，降低误合并风险。

---

## 7. 基础设施层

### 7.1 AiHttpClient：HTTP 调用封装

所有 AI 调用的底层 HTTP 客户端，集中处理：

| 功能 | 实现 |
|------|------|
| **RestClient 缓存** | 按 baseUrl 缓存 RestClient 实例（`ConcurrentHashMap`），同一 baseUrl 复用同一个连接池 |
| **Bearer 鉴权** | 自动添加 `Authorization: Bearer <apiKey>` 头 |
| **连接超时** | 默认 5 秒（`app.ai.http.connect-timeout`） |
| **读取超时** | 默认 60 秒（`app.ai.http.read-timeout`）—— LLM 响应可能较慢 |
| **重试策略** | 默认 2 次，退避 1 秒。仅对以下错误重试：网络异常（ResourceAccessException）、429 限流、5xx 服务器错误 |
| **不重试的** | 4xx 业务错误（如 401 无效 API Key）、解析错误 |

### 7.2 AiResultCache：Redis 结果缓存

缓存三类高成本结果，key 中只放模型名和内容 hash，不暴露原始资料内容：

| 缓存类型 | Redis Key 格式 | TTL |
|----------|---------------|-----|
| 抽题结果 | `ai:extract:{model}:{sha256(segmentMd)}` | `app.cache.ai-result-ttl` |
| Embedding 结果 | `ai:embedding:{model}:{sha256(input)}` | 同上 |
| 合并裁决结果 | `ai:merge:{sha256(canonicalKey:candidateId)}` | 同上 |

**设计原则**：
- key 中只存 hash，不存原文（防止 Redis 泄露用户资料）
- 读取失败 → 返回 empty（降级，不影响导入）
- 写入失败 → 静默忽略（缓存是加速手段，不是业务必要条件）

### 7.3 AiCallLog：调用审计

数据库表 `ai_call_log`，记录每次 AI 抽题的状态：

| 字段 | 内容 |
|------|------|
| `provider` | "deepseek" |
| `model` | "deepseek-v4-flash" |
| `task` | "question_extraction" |
| `request_hash` | SHA-256(输入 Markdown 片段) |
| `response_status` | "OK" / "RATE_LIMITED" / "FAILED" |
| `error_message` | 失败原因（截断到 500 字符） |

**不存原始 Markdown**：避免把用户资料全文写入审计表。

---

## 8. 配置说明

```properties
# ── DeepSeek 聊天模型 ──
DEEPSEEK_API_KEY=sk-xxx                  # 必填，否则抽题降级为规则模式
DEEPSEEK_BASE_URL=https://api.deepseek.com
DEEPSEEK_MODEL=deepseek-v4-flash          # 快而便宜，适合结构化 JSON 输出
DEEPSEEK_TEMPERATURE=0.2                  # 低温度保证 JSON 一致性
DEEPSEEK_MAX_TOKENS=4096                  # 单次最大输出长度

# ── Embedding 服务 ──
EMBEDDING_ENABLED=true                    # false 时跳过语义去重，只做精确去重
EMBEDDING_API_KEY=sk-xxx                  # 硅基流动 API Key
EMBEDDING_BASE_URL=https://api.siliconflow.cn/v1
EMBEDDING_MODEL=BAAI/bge-m3               # 多语言 Embedding 模型，1024 维
EMBEDDING_TOP_K=5                         # 召回最近邻候选题数量
EMBEDDING_MAX_DISTANCE=0.28               # 余弦距离阈值（越小越严格）

# ── HTTP 配置 ──
AI_HTTP_CONNECT_TIMEOUT=PT5S              # 连接超时 5 秒
AI_HTTP_READ_TIMEOUT=PT60S                # 读取超时 60 秒
AI_HTTP_MAX_ATTEMPTS=2                    # 最大重试次数
AI_HTTP_RETRY_BACKOFF=PT1S                # 重试退避 1 秒
```

---

## 9. 扩展指南：接入新的 LLM 供应商

只需要实现一个接口，业务代码零修改。

```java
// 以 Azure OpenAI 为例
@Component
public class AzureOpenAiClient implements ChatModelClient {

    @Override
    public boolean isConfigured() {
        return !appProperties.getAi().getAzure().getApiKey().isBlank();
    }

    @Override
    public Optional<String> chatJson(String systemPrompt, String userPrompt) {
        // 调用 Azure OpenAI 的 Chat Completions API
        // ...
    }
}
```

同样地，实现 `EmbeddingClient` 可以接入通义千问、Cohere 等 Embedding 服务：

```java
@Component
public class AliyunEmbeddingClient implements EmbeddingClient {
    // ...
}
```

Spring 的依赖注入会自动让 `DeepSeekQuestionExtractionService` 和 `HttpEmbeddingClient` 使用新的实现。
