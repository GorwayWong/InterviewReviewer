package com.gorway.interreview.practice;

/**
 * 复习卡当前处于的记忆状态。
 *
 * <p>NEW 表示题目刚进入题库尚未评分；其他状态来自最近一次 {@link MemoryGrade}。</p>
 */
public enum MemoryState {
    /**
     * 新题，尚未被用户复习过。
     */
    NEW,

    /**
     * 最近一次复习被评为忘记。
     */
    FORGOT,

    /**
     * 最近一次复习被评为模糊。
     */
    VAGUE,

    /**
     * 最近一次复习被评为记住。
     */
    REMEMBERED
}
