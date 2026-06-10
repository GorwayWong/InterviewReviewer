//
// ── 枚举类型（全部使用 string literal union，编译期类型安全）──

// 用户记忆评分（4 级 → FSRS Rating 映射）
// AGAIN/FORGOT → 完全忘记 → 间隔重置为最小值
// HARD/VAGUE   → 犹豫想起 → 间隔略微增长
// GOOD/REMEMBERED → 顺利想起 → 正常增长
// EASY         → 轻松想起 → 间隔大幅增长
export type MemoryGrade = 'AGAIN' | 'HARD' | 'GOOD' | 'EASY' | 'FORGOT' | 'VAGUE' | 'REMEMBERED'

// 记忆状态：NEW（未复习过）、FORGOT（忘了）、VAGUE（模糊）、REMEMBERED（记住了）
export type MemoryState = 'NEW' | 'FORGOT' | 'VAGUE' | 'REMEMBERED'

// 导入任务状态：PENDING（等待处理）→ PROCESSING（处理中）→ COMPLETED/FAILED
export type ImportStatus = 'PENDING' | 'PROCESSING' | 'COMPLETED' | 'FAILED'

export type StudyPlanStatus = 'ACTIVE' | 'ARCHIVED'

// 计划队列项类型：DUE（到期待复习）、NEW（新学）
export type StudyPlanItemType = 'DUE' | 'NEW'

// 计划队列项状态：PENDING（未处理）→ ANSWERED（已评分）/ SKIPPED（已跳过）
export type StudyPlanItemStatus = 'PENDING' | 'ANSWERED' | 'SKIPPED'
