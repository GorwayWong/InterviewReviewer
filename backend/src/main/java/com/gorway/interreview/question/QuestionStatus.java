package com.gorway.interreview.question;

/**
 * 题目生命周期状态。
 */
public enum QuestionStatus {
    /**
     * 可在题库和练习中使用。
     */
    ACTIVE,

    /**
     * 归档题，预留给未来“隐藏但不物理删除”的场景。
     */
    ARCHIVED
}
