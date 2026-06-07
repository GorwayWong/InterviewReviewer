<template>
  <el-card class="review-card" shadow="never">
    <template #header>
      <div class="review-card__header">
        <div>
          <div class="review-card__title">当前题目</div>
          <div class="review-card__meta">
            <el-tag size="small" type="info">{{ reviewCard.memoryState }}</el-tag>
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

defineProps<{
  question: QuestionDto
  reviewCard: ReviewCardDto
  answerVisible: boolean
}>()
</script>
