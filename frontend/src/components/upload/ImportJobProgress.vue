<template>
  <el-card v-if="job" class="import-job-progress glass-card" shadow="never">
    <template #header>
      <div class="import-job-progress__header">
        <div>
          <span v-if="title" class="import-job-progress__title">{{ title }}</span>
          <span v-else class="import-job-progress__title--placeholder">Markdown 分段进度</span>
        </div>
        <el-tag :type="tagType" effect="dark">{{ statusText }}</el-tag>
      </div>
    </template>

    <el-progress :percentage="job.progress" :status="progressStatus" :format="formatProgress" :stroke-width="8" />

    <div class="import-job-progress__meta">
      <span>{{ segmentText }}</span>
      <span class="import-job-progress__jobid">Job: {{ job.jobId }}</span>
    </div>

    <el-alert v-if="job.warning" :title="job.warning" type="warning" show-icon :closable="false" style="margin-top: 14px" />
    <el-alert v-if="job.errorMessage" :title="job.errorMessage" type="error" show-icon :closable="false" style="margin-top: 14px" />
  </el-card>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import type { ImportJobResponse } from '@/types/import'

const props = defineProps<{
  job: ImportJobResponse | null
  title?: string
}>()

const tagType = computed(() => {
  switch (props.job?.status) {
    case 'COMPLETED':
      return 'success'
    case 'FAILED':
      return 'danger'
    case 'PROCESSING':
      return ''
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
