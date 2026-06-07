<template>
  <el-card v-if="job" class="import-job-progress" shadow="never">
    <template #header>
      <div class="import-job-progress__header">
        <span>Markdown 分段进度</span>
        <el-tag :type="tagType">{{ statusText }}</el-tag>
      </div>
    </template>

    <el-progress :percentage="job.progress" :status="progressStatus" :format="formatProgress" />
    <div class="import-job-progress__meta">
      <span>{{ segmentText }}</span>
      <span>Job: {{ job.jobId }}</span>
    </div>

    <el-alert v-if="job.warning" :title="job.warning" type="warning" show-icon :closable="false" />
    <el-alert v-if="job.errorMessage" :title="job.errorMessage" type="error" show-icon :closable="false" />
  </el-card>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import type { ImportJobResponse } from '@/types/import'

const props = defineProps<{
  job: ImportJobResponse | null
}>()

const tagType = computed(() => {
  switch (props.job?.status) {
    case 'COMPLETED':
      return 'success'
    case 'FAILED':
      return 'danger'
    case 'PROCESSING':
      return 'primary'
    default:
      return 'info'
  }
})

const statusText = computed(() => {
  switch (props.job?.status) {
    case 'PENDING':
      return '等待中'
    case 'PROCESSING':
      return '处理中'
    case 'COMPLETED':
      return '已完成'
    case 'FAILED':
      return '失败'
    default:
      return '-'
  }
})

const segmentText = computed(() => {
  if (!props.job) return ''
  if (props.job.totalSegments === 0) {
    return '正在准备分段'
  }
  return `已处理 ${props.job.processedSegments} / ${props.job.totalSegments} 个 Markdown 分段`
})

const progressStatus = computed(() => {
  if (props.job?.status === 'COMPLETED') return 'success'
  if (props.job?.status === 'FAILED') return 'exception'
  return undefined
})

function formatProgress(percentage: number) {
  return `${percentage}%`
}
</script>
