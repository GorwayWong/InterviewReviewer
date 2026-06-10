<template>
  <div class="grade-buttons">
    <el-button type="danger" :loading="loading" @click="emit('grade', 'AGAIN')">
      忘记了 <kbd>A</kbd>
    </el-button>
    <el-button type="warning" :loading="loading" @click="emit('grade', 'HARD')">
      困难 <kbd>S</kbd>
    </el-button>
    <el-button type="primary" :loading="loading" @click="emit('grade', 'GOOD')">
      想起 <kbd>D</kbd>
    </el-button>
    <el-button type="success" :loading="loading" @click="emit('grade', 'EASY')">
      秒会 <kbd>F</kbd>
    </el-button>
  </div>
</template>

<script setup lang="ts">
import type { MemoryGrade } from '@/types/enums'

// ── 四个评分按钮 ──
// 对应 FSRS 算法的 4 级 Rating：
//   AGAIN → Rating.AGAIN（完全忘记，间隔归零）
//   HARD  → Rating.HARD （犹豫想起，间隔微增）
//   GOOD  → Rating.GOOD （顺利想起，正常增长）
//   EASY  → Rating.EASY （轻松想起，大幅增长）
// 每个按钮旁边显示快捷键字母（A/S/D/F），实际快捷键由 usePracticeShortcuts 绑定。

/** loading 为 true 时四个按钮全部禁用（正在提交评分中） */
defineProps<{
  loading?: boolean
}>()

const emit = defineEmits<{
  /** 用户点击任一按钮，抛出 MemoryGrade 给父组件 */
  grade: [grade: MemoryGrade]
}>()
</script>
