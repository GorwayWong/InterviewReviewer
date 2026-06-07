<template>
  <div class="grade-buttons">
    <el-button type="danger" :loading="loading" @click="emit('grade', 'FORGOT')">忘记了</el-button>
    <el-button type="warning" :loading="loading" @click="emit('grade', 'VAGUE')">模糊</el-button>
    <el-button type="success" :loading="loading" @click="emit('grade', 'REMEMBERED')">记住了</el-button>
  </div>
</template>

<script setup lang="ts">
import type { MemoryGrade } from '@/types/enums'

defineProps<{
  loading?: boolean
}>()

const emit = defineEmits<{
  grade: [grade: MemoryGrade]
}>()
</script>
