<template>
  <el-card class="review-card glass-card" shadow="never">
    <template #header>
      <div class="review-card__header">
        <div>
          <div class="review-card__title">当前题目</div>
          <div class="review-card__meta">
            <el-tag size="small" type="info" effect="dark">{{ reviewCard.memoryState }}</el-tag>
            <span>复习 {{ reviewCard.reviewCount }} 次</span>
            <span>下次：{{ relativeDue(reviewCard.dueAt) }}</span>
          </div>
        </div>
        <el-tag v-if="question.difficultyLabel" type="warning" effect="plain">
          {{ question.difficultyLabel }}
        </el-tag>
      </div>
    </template>

    <section>
      <h3>题面</h3>
      <MarkdownRenderer :source="question.stemMd" />
    </section>

    <el-divider />

    <section v-if="answerVisible">
      <h3>答案</h3>
      <MarkdownRenderer v-if="question.answerMd" :source="question.answerMd" />
      <el-empty v-else description="这张题卡暂无答案" :image-size="80" />
    </section>
    <el-alert v-else title="先尝试独立回答，再点击显示答案。" type="info" :closable="false" />
  </el-card>
</template>

<script setup lang="ts">
import MarkdownRenderer from '@/components/markdown/MarkdownRenderer.vue'
import type { QuestionDto, ReviewCardDto } from '@/types/practice'
import { relativeDue } from '@/utils/datetime'

// ── 复习卡片 ──
// 展示题面（Markdown 渲染）+ 答案（点击显示后可见）。
// 组件只负责渲染，不处理「显示答案」/「评分」/「下一题」等交互——
// 这些由父组件（PracticePage）或 PracticeStore 控制。
//
// 属性分工：
//   question：题目的纯内容（题面和答案）
//   reviewCard：当前用户对这道题的记忆状态（stability/difficulty/reviewCount 等）
//   answerVisible：控制答案区域是否可见（由父组件切换）

defineProps<{
  question: QuestionDto
  reviewCard: ReviewCardDto
  answerVisible: boolean
}>()
</script>
