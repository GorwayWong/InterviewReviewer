# InterReview 刷题模块详解

> 本文档讲解后端练习模块的完整业务逻辑：两种刷题模式、FSRS 间隔复习调度、计划模式的数据模型和「不背单词」式每日队列分配算法。

---

## 目录

- [1. 刷题模块解决什么问题](#1-刷题模块解决什么问题)
- [2. 核心数据模型](#2-核心数据模型)
  - [2.1 实体层级关系图](#21-实体层级关系图)
  - [2.2 每个实体的业务含义](#22-每个实体的业务含义)
  - [2.3 实体的生命周期](#23-实体的生命周期)
- [3. 两种刷题模式](#3-两种刷题模式)
  - [3.1 自由刷题模式](#31-自由刷题模式)
  - [3.2 计划模式](#32-计划模式)
- [4. FSRS 间隔复习调度器](#4-fsrs-间隔复习调度器)
  - [4.1 什么是 FSRS](#41-什么是-fsrs)
  - [4.2 评分 → 调度结果](#42-评分--调度结果)
  - [4.3 调度参数配置](#43-调度参数配置)
  - [4.4 用户 4 级评分如何映射到 FSRS](#44-用户-4-级评分如何映射到-fsrs)
- [5. 计划模式完整业务流程](#5-计划模式完整业务流程)
  - [5.1 创建计划](#51-创建计划)
  - [5.2 每日刷题 session](#52-每日刷题-session)
  - [5.3 评分提交](#53-评分提交)
  - [5.4 跳过旧题](#54-跳过旧题)
  - [5.5 进入下一天](#55-进入下一天)
  - [5.6 调整计划天数](#56-调整计划天数)
  - [5.7 重置进度](#57-重置进度)
- [6. 关键算法详解](#6-关键算法详解)
  - [6.1 calculateNewQuota：新题配额计算](#61-calculatenewquota新题配额计算)
  - [6.2 ensureDay：跨天自动推进](#62-ensureday跨天自动推进)
  - [6.3 ensureDayItems：DUE + NEW 队列填充](#63-ensuredayitemsdue--new-队列填充)
  - [6.4 currentItem：DUE 优先 NEW](#64-currentitemdue-优先-new)
  - [6.5 sessionFor：一站式数据聚合](#65-sessionfor一站式数据聚合)
- [7. 并发安全设计](#7-并发安全设计)
- [8. API 完整列表](#8-api-完整列表)
- [9. 文件索引](#9-文件索引)

---

## 1. 刷题模块解决什么问题

用户通过导入 Markdown 笔记产生了题库（Question + ReviewCard）。刷题模块把这些题目按间隔复习算法（FSRS）推送给用户，并根据每次评分动态调整复习间隔。

核心命题：**在正确的时间让用户见到正确的题。**

- 刚学的新题 → 尽快再出现（巩固短期记忆）
- 遗忘的题 → 立刻复习
- 记得牢的题 → 间隔越来越长（1 天 → 3 天 → 7 天 → 15 天 → 30 天）

---

## 2. 核心数据模型

### 2.1 实体层级关系图

```
┌──────────────────────────────────────────────────────────────┐
│                       数据模型层级                             │
│                                                               │
│  Question (题目)                                               │
│  ├── id           — UUID                                      │
│  ├── userId       — 归属用户                                   │
│  ├── stemMd       — 题面 Markdown                             │
│  ├── answerMd     — 答案 Markdown（可为空）                    │
│  ├── canonicalKey — 精确去重 key（SHA-256）                    │
│  └── difficultyLabel — easy/medium/hard/unknown               │
│       │                                                       │
│       │ 1 : N（每个用户对同一题有独立的复习卡）                  │
│       ▼                                                       │
│  ReviewCard (复习卡)                                           │
│  ├── id           — UUID                                      │
│  ├── userId       — 归属用户                                   │
│  ├── question     — 关联的题目                                 │
│  ├── memoryState  — 当前记忆状态（NEW/FORGOT/VAGUE/REMEMBERED）│
│  ├── stability    — 记忆稳定度（越大越不容易忘）                │
│  ├── difficulty   — 主观难度（越大越难）                        │
│  ├── dueAt        — 下次到期时间                               │
│  ├── reviewCount  — 复习次数                                   │
│  ├── lapseCount   — 遗忘次数                                   │
│  └── fsrsCardJson — FSRS 状态快照 JSON                         │
│                                                               │
│  ── 计划模式额外层级 ──                                        │
│                                                               │
│  StudyPlan (复习计划)                                          │
│  ├── id           — UUID                                      │
│  ├── userId       — 归属用户                                   │
│  ├── topicId      — 绑定的主题                                 │
│  ├── durationDays — 总天数（5/10/15/20/25/30）                 │
│  ├── currentDayNumber — 当前第几天（1-based）                  │
│  ├── currentStudyDate — 当前学习日期                            │
│  └── status       — ACTIVE / ARCHIVED                         │
│       │                                                       │
│       │ 1 : N                                                    │
│       ▼                                                       │
│  StudyPlanDay (计划中的一天)                                    │
│  ├── id           — UUID                                      │
│  ├── planId       — 所属计划                                   │
│  ├── dayNumber    — 第几天                                     │
│  ├── studyDate    — 这一天的日期                               │
│  ├── newQuota     — 当天新题配额                                │
│  └── completedAt  — 完成时间（null=未完成）                     │
│       │                                                       │
│       │ 1 : N                                                    │
│       ▼                                                       │
│  StudyPlanItem (当天队列中的一道题)                             │
│  ├── id           — UUID                                      │
│  ├── planId       — 所属计划                                   │
│  ├── planDayId    — 所属天                                     │
│  ├── reviewCardId — 指向复习卡                                 │
│  ├── itemType     — DUE（到期旧题）/ NEW（新题）               │
│  ├── status       — PENDING / ANSWERED / SKIPPED               │
│  └── position     — 队列中的排序位置                            │
│                                                               │
│  ReviewLog (复习日志)                                           │
│  ├── id           — UUID                                      │
│  ├── reviewCardId — 关联的复习卡                               │
│  ├── grade        — 用户的评分（AGAIN/HARD/GOOD/EASY 等）      │
│  ├── responseMs   — 反应时间（毫秒）                            │
│  ├── reviewedAt   — 复习时间                                   │
│  └── schedulerSnapshotJson — 调度快照 JSON                     │
└──────────────────────────────────────────────────────────────┘
```

### 2.2 每个实体的业务含义

| 实体 | 一句话解释 | 为什么需要它 |
|------|-----------|-------------|
| **Question** | 题目的纯内容（题面 + 答案） | 题目本身不关心用户的记忆状态——不同用户对同一题的记忆状态不同 |
| **ReviewCard** | 用户对某道题的记忆状态 | 每个用户独立维护 stability / difficulty / dueAt。同一道 Java 题，A 用户记得很牢（间隔 30 天），B 用户刚学（间隔 1 天） |
| **StudyPlan** | 一个刷题计划 | 绑定主题和天数，控制每天新题配额。同时只有一个 ACTIVE 计划 |
| **StudyPlanDay** | 计划中的一天 | 记录当天的 newQuota（配额），用于填充队列。跨天自动推进 |
| **StudyPlanItem** | 当天队列中的一道题 | DUE（到期旧题）排前面，NEW（新题）排后面。状态原子转换防并发 |
| **ReviewLog** | 每次复习的审计记录 | ReviewCard 只有当前状态，ReviewLog 保留历史，供分析用户学习曲线 |

### 2.3 实体的生命周期

```
导入 Markdown
  │
  ├── 创建 Question ────────────────→ 永久存在（除非删除）
  └── 创建 ReviewCard ──────────────→ 永久存在（除非删除）
         │
         │ memoryState: NEW
         │ stability: 1.0, difficulty: 5.0
         │ dueAt: now（立即到期）
         │
         │ 用户第一次评分
         ▼
         memoryState: FORGOT / VAGUE / REMEMBERED
         stability: 1.5~3.0（FSRS 计算）
         difficulty: 4.0~6.0
         dueAt: 几小时 / 1 天 / 3 天后

  StudyPlan ────→ ACTIVE → 完成或用户新建计划 → ARCHIVED
  StudyPlanDay ─→ 创建 → 填充队列 → 全部完成 → completedAt 非空
  StudyPlanItem ─→ PENDING → ANSWERED（评分）
                           → SKIPPED（跳过）

  ReviewLog ────→ 每次评分写入一条，不可修改（只追加）
```

---

## 3. 两种刷题模式

InterReview 支持两种刷题模式，用户通过前端 `PracticePage.vue` 在当前计划创建前后切换。

### 3.1 自由刷题模式

| 特点 | 说明 |
|------|------|
| **入口** | `GET /api/practice/next` → `POST /api/practice/review` |
| **Service** | `PracticeService` |
| **卡片选择** | 按 `practiceComparator` 排序，到期优先、遗忘优先 |
| **状态** | 前端未使用，保留作为备选方案 |
| **适合场景** | 无计划随机刷题、按到期时间刷全部题库 |

#### 核心方法：`PracticeService.next()`

```java
// ① 查用户所有复习卡 → ② 过滤新卡？→ ③ 多级排序 → ④ offset 定位
List<ReviewCard> candidates = reviewCardRepository.findPracticeCandidates(userId, topicIds, useTopics);
List<ReviewCard> ordered = candidates.stream()
    .filter(card -> includeNew || card.getMemoryState() != MemoryState.NEW)
    .sorted(practiceComparator(now))  // 到期优先 > 状态优先 > id 兜底
    .toList();
return NextCardResponse.from(ordered.get(offset), offset + 1, ordered.size());
```

### 3.2 计划模式（当前主流程）

| 特点 | 说明 |
|------|------|
| **入口** | `POST /api/practice/plans` → `GET /api/practice/session` → `POST /api/practice/session/items/{id}/review` |
| **Service** | `StudyPlanPracticeService` |
| **设计灵感** | 不背单词 App：每天先复习到期旧词再学新词 |
| **队列顺序** | DUE（到期旧题）全部完成 → NEW（今日新题配额） |
| **天数** | 5 / 10 / 15 / 20 / 25 / 30 天可配 |
| **新题配额** | `ceil(剩余新题数 / 剩余天数)` 每天均分 |

#### 为什么需要计划模式

假设题库有 200 道 Java 面试题，用户希望 10 天刷完：

- **自由模式**：按到期时间，可能前 3 天密集、后 10 天空白
- **计划模式**：每天 200/10 = 20 道新题 + 到期的旧题，节奏可控

计划模式保证用户在给定时间内见完所有新题，并且到期的旧题自动插入每日队列。

---

## 4. FSRS 间隔复习调度器

### 4.1 什么是 FSRS

FSRS（Free Spaced Repetition Scheduler）是一种基于记忆模型的开源间隔复习算法，是 Anki 的 SM-2 的现代替代品。

| 维度 | SM-2（Anki 传统） | FSRS（本项目） |
|------|-------------------|---------------|
| 模型 | 单一 ease factor | stability + difficulty 双维度 |
| 适应性 | 固定公式 | 机器学习优化参数 |
| 遗忘预测 | 无 | desiredRetention=0.9（预测用户 90% 概率记住） |
| 间隔上限 | 无 | maximumInterval = 30 天 |

### 4.2 评分 → 调度结果

```
用户评分（AGAIN / HARD / GOOD / EASY）
  │
  │ toFsrsRating()
  ▼
FSRS Rating（AGAIN / HARD / GOOD / EASY）
  │
  │ scheduler.reviewCard(fsrsCard, rating, now)
  ▼
FSRS Card（updated）
  ├── stability:  3.14  ← 稳定度：越高表示越不容易忘记
  ├── difficulty: 5.20  ← 难度：越高表示越难
  ├── due:        3 天后
  └── state:      REVIEW
  │
  │ 回写 ReviewCard 字段
  ▼
ReviewCard
  ├── memoryState: REMEMBERED
  ├── stability:   3.14
  ├── difficulty:  5.20
  ├── dueAt:       3 天后
  ├── reviewCount: 5（+1）
  ├── lapseCount:  0（本次非遗忘）
  ├── lastRating:  "GOOD"
  └── fsrsCardJson: "{\"stability\":3.14,\"difficulty\":5.20,...}"
```

### 4.3 调度参数配置

```java
Scheduler.builder()
    .desiredRetention(0.9)        // 期望保留率：90% 概率记住 → 复习间隔适中
    .learningSteps(new Duration[]{})  // 不分阶段学习 → 直接进入主调度
    .relearningSteps(new Duration[]{})
    .maximumInterval(30)          // 最大间隔 30 天 → 面试备考不需要间隔几个月
    .enableFuzzing(false)         // 禁用到期时间微调 → 可预测
    .build();
```

### 4.4 用户 4 级评分如何映射到 FSRS

| 用户评分 | FSRS Rating | 间隔变化 | 记忆状态 |
|----------|-------------|----------|----------|
| **AGAIN**（忘了） | AGAIN | 归零：下次 10 分钟内再出现 | FORGOT |
| **FORGOT**（忘了） | AGAIN | 同上 | FORGOT |
| **HARD**（困难） | HARD | 微增：1 天 → 1.5 天 | VAGUE |
| **VAGUE**（模糊） | HARD | 微增 | VAGUE |
| **GOOD**（想起） | GOOD | 正常增长：1 天 → 3 天 → 7 天 | REMEMBERED |
| **REMEMBERED**（记住） | GOOD | 同上 | REMEMBERED |
| **EASY**（秒会） | EASY | 大幅增长：1 天 → 5 天 → 15 天 | REMEMBERED |

**关键点**：FORGOT/VAGUE/REMEMBERED 是旧的前端评分习惯保留的，内部映射到标准的 AGAIN/HARD/GOOD/EASY 4 级。新前端只发这 4 个值。

---

## 5. 计划模式完整业务流程

### 5.1 创建计划

```
POST /api/practice/plans
{
  "topicId": "uuid-of-Java",
  "durationDays": 10
}
```

**后端处理**（`StudyPlanPracticeService.createPlan()`）：

```
① 校验天数 ∈ [5, 10, 15, 20, 25, 30]

② 校验主题存在（且属于当前用户）

③ 归档旧计划：
   UPDATE study_plan SET status=ARCHIVED, archived_at=now
   WHERE user_id=? AND status=ACTIVE

④ 创建新计划：
   INSERT INTO study_plan (userId, topicId, durationDays=10, currentDayNumber=1)

⑤ 生成首个 session → 返回：
   {
     plan: { topicName: "Java", currentDayNumber: 1, durationDays: 10 },
     currentItem: {
       itemType: "DUE",               ← 如果有到期旧题
       reviewCard: { memoryState: "FORGOT", stability: 1.2, ... },
       question: { stemMd: "HashMap 的工作原理是...", answerMd: "..." }
     },
     todayNewQuota: 12,               ← 100题 / 9天剩余 ≈ 12
     todayNewCompleted: 0,
     todayNewTotal: 0,
     position: 1,
     completed: false
   }
```

### 5.2 每日刷题 session

`GET /api/practice/session` 是计划模式的核心接口——一次调用拿到前端需要的全部数据。

**前端调用时机**：页面挂载（`onMounted`）、评分后、跳过后、切换主题后。

**返回的 StudySessionResponse 详解**：

| 字段 | 含义 | 前端用途 |
|------|------|----------|
| `plan` | 计划元数据 | 顶部显示"Java · Day 3 / 10" |
| `dayNumber` | 当前第几天 | 进度条参考 |
| `studyDate` | 今天的日期 | 显示"2026-06-12" |
| `todayNewQuota` | 今天的新题配额 | 展示`新题配额 12 道` |
| `todayNewCompleted` | 已完成新题数 | 显示`新题 5 / 12` |
| `todayNewTotal` | 今天总新题数 | 同上 |
| `duePendingCount` | 当前队列中未完成的到期题 | 显示`旧题还剩 3 道` |
| `dueBacklogCount` | 该主题下所有到期但未进入队列的卡 | 显示`旧题积压 8 道` |
| `completedCount` | 已完成总数 | 显示`已做 15 / 28 题` |
| `totalCount` | 队列总条目数 | 同上 |
| `position` | 当前题在队列中的位置 | 显示`第 16 题` |
| `completed` | 今天是否全部完成 | 显示「继续下一天」按钮 |
| `currentItem` | 当前题 | `ReviewCard` 组件渲染题面 + 答案 |
| `topicTotalCards` | 该主题总题数 | "已复习 58 / 200 题" |
| `topicReviewedCards` | 该主题已复习题数 | 同上 |

### 5.3 评分提交

```
POST /api/practice/session/items/{itemId}/review
{
  "memoryGrade": "GOOD",
  "responseMs": 4500    ← 看到题目到评分的时间差（可选）
}
```

**后端处理**（`StudyPlanPracticeService.reviewItem()`）：

```
① 获取当前活跃计划 + 校验主题

② 获取 StudyPlanItem（通过 planId 双重校验）

③ 原子状态转换：
   UPDATE study_plan_item
   SET status = ANSWERED, answered_at = now
   WHERE id = ? AND plan_id = ? AND status = PENDING

   如果 affected_rows == 0：
     → 被其他并发请求已处理 → log.warn → 直接返回当前 session

④ 获取 item 对应的 ReviewCard → 调 FSRS 调度器

⑤ 写入 ReviewLog（调度快照 JSON + grade + responseMs）

⑥ 返回新 StudySessionResponse（currentItem = 下一道题）
```

```mermaid
sequenceDiagram
    participant F as 前端 PracticePage
    participant C as PracticeController
    participant SP as StudyPlanPracticeService
    participant RS as ReviewScheduler
    participant DB as PostgreSQL

    F->>C: POST /session/items/{id}/review<br/>{ memoryGrade: "GOOD", responseMs: 4500 }
    C->>SP: reviewItem(itemId, request)

    SP->>DB: 查当前 ACTIVE plan
    SP->>DB: 查 StudyPlanItem (id + planId)
    
    Note over SP,DB: 原子状态转换 PENDING → ANSWERED
    SP->>DB: UPDATE SET status=ANSWERED WHERE status=PENDING
    alt affected_rows == 0
        SP-->>C: 已被并发处理 → 返回当前 session
    end

    SP->>DB: 查 ReviewCard (id + userId)
    SP->>RS: apply(card, "GOOD", now, 4500)
    RS-->>SP: ScheduleResult(stability=3.14, difficulty=5.2, dueAt=3天后)
    
    SP->>DB: INSERT review_log (grade, responseMs, snapshotJson)
    
    Note over SP: JPA 脏检查自动 UPDATE review_card

    SP->>SP: sessionFor(plan, topic, now)
    SP-->>C: StudySessionResponse (currentItem=下一题)
    C-->>F: 新 session → 前端渲染下一题
```

### 5.4 跳过旧题

```
POST /api/practice/session/items/{itemId}/skip
```

| 规则 | 说明 |
|------|------|
| 只有 DUE 类型可跳过 | NEW 必须评分（没学过不能跳过） |
| 原子状态转换 | PENDING → SKIPPED |
| 不调用 FSRS | 跳过不影响记忆状态（下次还会出现） |

### 5.5 进入下一天

```
POST /api/practice/plans/{planId}/advance-day
```

**前提**：当天所有 PENDING item 为 0（全部已完成或跳过）。

```
① 检查当天没有剩余 PENDING item

② currentDayNumber += 1
   currentStudyDate = 今天

③ 生成新 StudyPlanDay + 新队列 → 返回新 session
```

### 5.6 调整计划天数

```
PATCH /api/practice/plans/{planId}/reschedule
{ "durationDays": 20 }
```

原计划 10 天 → 改为 20 天：不重置已完成的进度，只重新计算 `newQuota`。

效果：剩余新题数 / 更多剩余天数 → 每天新题变少，节奏变缓。

### 5.7 重置进度

```
POST /api/practice/plans/{planId}/reset
```

```
① 旧 plan → status=ARCHIVED

② 所有 reviewCard 回归初始状态：
   stability=1.0, difficulty=5.0, dueAt=now, memoryState=NEW
   reviewCount=0, lapseCount=0, fsrsCardJson=null

③ 创建新 plan → currentDayNumber=1

④ 历史 ReviewLog 保留（不删除）
```

注意：`bulkResetByUserAndTopic` 用批量 UPDATE SQL 而不是逐行修改，性能更好。

---

## 6. 关键算法详解

### 6.1 calculateNewQuota：新题配额计算

```java
newQuota = ceil(remainingNewCards / remainingDays)
```

**举例**：

| 场景 | 剩余新题 | 剩余天数 | 计算 | 配额 |
|------|----------|----------|------|------|
| 第 1 天（10 天计划） | 100 道 | 10 天 | ceil(100/10) | 10 道 |
| 第 5 天（学了 42 道） | 58 道 | 6 天 | ceil(58/6) | 10 道 |
| 第 9 天（学了 88 道） | 12 道 | 2 天 | ceil(12/2) | 6 道 |
| 第 10 天（最后一天） | 6 道 | 1 天 | ceil(6/1) | 6 道 |

最后一天剩余天数 = 1，必然刚好学完。

### 6.2 ensureDay：跨天自动推进

```java
StudyPlanDay ensureDay(plan, now) {
    // ① 查当前 dayNumber 对应的 StudyPlanDay
    StudyPlanDay day = findByPlanIdAndDayNumber(plan.getId(), plan.getCurrentDayNumber());

    // ② 已完成 + 日期跨天 → 自动推进
    if (day != null && day.getCompletedAt() != null
        && plan.getCurrentStudyDate().isBefore(today)) {
        plan.currentDayNumber++;    // 第 3 天 → 第 4 天
        plan.currentStudyDate = today;
        day = null;                 // 触发新建
    }

    // ③ 有有效 day → 直接返回
    if (day != null) return day;

    // ④ 创建新 day（含 newQuota）
    return save(newDay(plan, calculateNewQuota(plan)));
}
```

**跨天自动推进的例子**：

```
Day 3 完成时间：2026-06-10 23:00
下次登录：       2026-06-12 09:00

调用 session() 时：
  查 Day 3 → completedAt 非空 → currentStudyDate 是 6/10 → < 6/12 → 自动推进
  currentDayNumber 变成 4 → newQuota 重新计算 → 返回 Day 4 的队列
```

### 6.3 ensureDayItems：DUE + NEW 队列填充

```java
void ensureDayItems(plan, day, now) {
    // ① 查现有队列项 → existingCardIds（用于去重）
    List<StudyPlanItem> existing = findByPlanDayIdOrderByPositionAsc(day.getId());
    Set<UUID> existingCardIds = existing.map(StudyPlanItem::getReviewCardId).collect(Set);

    int nextPosition = existing.map(StudyPlanItem::getPosition).max().orElse(0) + 1;

    // ② 填充 DUE 到期卡
    for (ReviewCard dueCard : findDueReviewedByTopic(userId, topicId, now)) {
        if (existingCardIds.add(dueCard.getId())) {
            save(item(plan, day, dueCard, DUE, nextPosition++));
        }
    }

    // ③ 计算剩余新题配额
    long existingNewCount = existing.filter(itemType == NEW).count();
    long slots = max(0, day.getNewQuota() - existingNewCount);
    if (slots == 0) return;

    // ④ 填充 NEW 新题（按创建时间排序）
    for (ReviewCard newCard : findNewByTopic(userId, topicId)) {
        if (slots == 0) break;
        if (existingCardIds.add(newCard.getId())) {
            save(item(plan, day, newCard, NEW, nextPosition++));
            slots--;
        }
    }
}
```

**为什么 DUE 排在前面？**

DUE 卡的 position 从 1 开始赋值，NEW 卡在 DUE 之后继续。`currentItem` 方法按 position 顺序查找第一个 PENDING 的 DUE，所以用户永远先复习到期旧题。

### 6.4 currentItem：DUE 优先 NEW

```java
StudyPlanItem currentItem(items) {
    return items.stream()
        .filter(status == PENDING)
        .filter(itemType == DUE)      // ① 先把到期的清掉
        .findFirst()
        .orElseGet(() -> items.stream()
            .filter(status == PENDING)
            .filter(itemType == NEW)   // ② 到期题清完了，再学新题
            .findFirst()
            .orElse(null));            // ③ 都没了 → 今天已完成
}
```

### 6.5 sessionFor：一站式数据聚合

这是计划模式最核心的聚合方法——被 `createPlan`、`session`、`reviewItem`、`skipItem`、`advanceDay` 等共用：

```java
StudySessionResponse sessionFor(plan, topic, now) {
    // ① 确保今天有 StudyPlanDay（跨天自动推进）
    StudyPlanDay day = ensureDay(plan, now);

    // ② 填充满当日队列（DUE 到期卡 + NEW 新题配额）
    ensureDayItems(plan, day, now);

    // ③ 查所有队列项，按 position 排序
    List<StudyPlanItem> items = findByPlanDayIdOrderByPositionAsc(day.getId());

    // ④ 找当前题（DUE 优先，然后 NEW）
    StudyPlanItem currentItem = currentItem(items);
    if (currentItem == null && day.getCompletedAt() == null) {
        day.setCompletedAt(now); // 标记今天完成
    }

    // ⑤ 统计汇总
    long completedCount = items.filter(status != PENDING).count();
    long duePendingCount = items.filter(type == DUE && status == PENDING).count();
    long newCompleted   = items.filter(type == NEW && status == ANSWERED).count();
    long newTotal       = items.filter(type == NEW).count();
    long dueBacklog     = countDueReviewedByTopic(topicId); // 所有到期但不在队列里的
    long topicTotal     = countByTopic(topicId);
    long topicReviewed  = topicTotal - countNewByTopic(topicId);

    // ⑥ 返回完整 session
    return new StudySessionResponse(planDto, dayNumber, studyDate,
        newQuota, newCompleted, newTotal,
        duePending, dueBacklog, completedCount, totalCount,
        position, currentItem == null, currentItemDto,
        topicTotal, topicReviewed);
}
```

---

## 7. 并发安全设计

计划模式有潜在的并发问题（用户快速双击评分按钮、两个标签页同时刷题）。

### 原子状态转换（最佳防护）

```sql
-- transitionToAnswered
UPDATE study_plan_item
SET status = 'ANSWERED', answered_at = ?
WHERE id = ? AND plan_id = ? AND status = 'PENDING';

-- transitionToSkipped
UPDATE study_plan_item
SET status = 'SKIPPED', skipped_at = ?
WHERE id = ? AND plan_id = ? AND status = 'PENDING' AND item_type = 'DUE';
```

两个请求同时评分同一个 item：

```
请求 A: UPDATE ... WHERE status='PENDING' → affected_rows=1 ✅
请求 B: UPDATE ... WHERE status='PENDING' → affected_rows=0 ❌

请求 B 检查 affected_rows==0 → log.warn + 直接返回当前 session
```

| 防护层 | 位置 | 作用 |
|--------|------|------|
| 数据库原子 UPDATE | `StudyPlanItemRepository` | 核心防护：状态转换同时校验旧状态 |
| `submitting` 守卫 | 前端 `practiceStore.ts` | 按钮 loading + 键盘快捷键防并发 |
| `log.warn` 通知 | `StudyPlanPracticeService` | 运维可观测：发生并发时的日志 |

---

## 8. API 完整列表

| Method | Path | 所属模式 | 说明 |
|--------|------|----------|------|
| `GET` | `/api/practice/next` | 自由刷题 | 获取下一张待练习的题卡 |
| `POST` | `/api/practice/review` | 自由刷题 | 提交一次记忆评分 |
| `POST` | `/api/practice/plans` | 计划模式 | 创建刷题计划 |
| `GET` | `/api/practice/session` | 计划模式 | 获取当前 session（核心入口） |
| `POST` | `/api/practice/session/items/{id}/review` | 计划模式 | 对队列中的题评分 |
| `POST` | `/api/practice/session/items/{id}/skip` | 计划模式 | 跳过到期旧题 |
| `POST` | `/api/practice/plans/{id}/advance-day` | 计划模式 | 进入下一天 |
| `PATCH` | `/api/practice/plans/{id}/reschedule` | 计划模式 | 调整计划天数 |
| `POST` | `/api/practice/plans/{id}/reset` | 计划模式 | 重置计划进度 |
| `PATCH` | `/api/practice/questions/{id}/answer` | 通用 | 修改题目答案 |
| `DELETE` | `/api/practice/questions/{id}` | 通用 | 删除题目 |

---

## 9. 文件索引

### 后端

| 文件 | 核心方法 | 说明 |
|------|----------|------|
| `practice/PracticeController.java` | `next()`, `review()`, `createPlan()`, `session()`, `reviewSessionItem()`, `skipSessionItem()`, `advanceDay()`, `reschedulePlan()`, `resetPlan()` | HTTP 接口层 |
| `practice/PracticeService.java` | `next()`, `review()`, `practiceComparator()` | 自由刷题模式 |
| `practice/StudyPlanPracticeService.java` | `createPlan()`, `session()`, `reviewItem()`, `skipItem()`, `advanceDay()`, `sessionFor()`, `ensureDay()`, `ensureDayItems()`, `calculateNewQuota()`, `currentItem()` | 计划模式核心 |
| `practice/ReviewScheduler.java` | `apply()`, `fsrsCard()`, `toFsrsRating()`, `toMemoryState()` | FSRS 调度器封装 |
| `practice/ReviewCard.java` | — | 复习卡实体 |
| `practice/ReviewCardRepository.java` | `findPracticeCandidates()`, `findDueReviewedByTopic()`, `findNewByTopic()`, `countNewByTopic()`, `bulkResetByUserAndTopic()` | 复习卡查询 |
| `practice/ReviewLog.java` | — | 复习日志实体 |
| `practice/ReviewLogRepository.java` | — | 复习日志查询 |
| `practice/StudyPlan.java` | — | 计划实体 |
| `practice/StudyPlanDay.java` | — | 计划日实体 |
| `practice/StudyPlanItem.java` | — | 计划队列项实体 |
| `practice/StudyPlanItemRepository.java` | `transitionToAnswered()`, `transitionToSkipped()` | 原子状态转换 |
| `practice/StudyPlanRepository.java` | `archiveActivePlans()` | 归档旧计划 |
| `practice/PracticeDtos.java` | 所有 DTO | 请求/响应模型 |
| `practice/MemoryGrade.java` | — | 用户评分枚举 |
| `practice/MemoryState.java` | — | 记忆状态枚举 |

### 前端

| 文件 | 说明 |
|------|------|
| `api/practice.api.ts` | 练习 API 调用 |
| `stores/practice.store.ts` | 练习状态管理（session / submitting / answerVisible） |
| `pages/practice/PracticePage.vue` | 练习主页面（选题 → 显答案 → 评分 → 下一题） |
| `components/practice/ReviewCard.vue` | 复习卡片（题面 + 答案） |
| `components/practice/GradeButtons.vue` | 评分按钮（A/S/D/F 快捷键） |
| `components/practice/TopicPlanPicker.vue` | 主题选择 + 创建计划 |
| `composables/usePracticeShortcuts.ts` | 键盘快捷键（Space/A/S/D/F/→） |
| `types/practice.ts` | 练习类型定义 |

---

## 附录：关键概念速查

| 术语 | 一句话解释 |
|------|-----------|
| **FSRS** | Free Spaced Repetition Scheduler——基于 stability + difficulty 双维度的间隔复习算法 |
| **ReviewCard** | 用户对某道题的复习状态卡。同一题不同用户有独立的 ReviewCard |
| **stability** | 记忆稳定度。越高 = 越不容易忘 = 间隔越长。初始 1.0，平均可达 10+ |
| **difficulty** | 主观难度。越高 = 越难记住。初始 5.0，GOOD/EASY 后下降，AGAIN 后上升 |
| **dueAt** | 下次应该复习的时间。新题 = now（立即到期），复习后 = FSRS 计算 |
| **StudyPlan** | 刷题计划。绑定主题 + 天数。每个用户同时只有一个 ACTIVE |
| **StudyPlanDay** | 计划中的一天。存储 newQuota（当日新题配额） |
| **StudyPlanItem** | 当天队列中的一道题。DUE（到期旧题）或 NEW（新题配额） |
| **newQuota** | `ceil(剩余新题 / 剩余天数)`。保证均匀分配 |
| **ReviewLog** | 每次复习的审计记录。ReviewCard 是当前状态，ReviewLog 是历史行为 |
| **transitionToAnswered** | `UPDATE ... SET status=ANSWERED WHERE status=PENDING`——原子操作防并发 |
| **DUE 优先 NEW** | 用户每天先复习到期的旧题，全部完成后才学新题 |
| **currentItem** | 队列中第一个 PENDING 的 DUE，没有则取第一个 NEW，都没有 = 今天已完成 |
