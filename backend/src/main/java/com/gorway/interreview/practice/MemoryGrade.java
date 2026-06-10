package com.gorway.interreview.practice;

/**
 * 用户在一次复习结束时给出的记忆反馈。
 *
 * <p>它是调度器的输入，会被映射到复习卡的 {@link MemoryState}。</p>
 */
public enum MemoryGrade {
    /**
     * FSRS Again：忘记或答错。
     */
    AGAIN,

    /**
     * FSRS Hard：想起来了，但非常吃力。
     */
    HARD,

    /**
     * FSRS Good：正常想起。
     */
    GOOD,

    /**
     * FSRS Easy：轻松想起。
     */
    EASY,

    /**
     * 已经忘记，需要短间隔补救。
     */
    FORGOT,

    /**
     * 有印象但不稳定，需要较快再次复习。
     */
    VAGUE,

    /**
     * 能顺利回忆，可以延长下次复习间隔。
     */
    REMEMBERED
}
