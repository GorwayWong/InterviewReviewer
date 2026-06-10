<template>
  <div class="documents-page">
    <div class="documents-page__header">
      <h2>Markdown 管理</h2>
      <router-link to="/upload">
        <el-button type="primary" :icon="UploadIcon">导入</el-button>
      </router-link>
    </div>

    <el-table
      v-loading="loading"
      :data="documents"
      row-key="documentId"
      class="documents-page__table"
      empty-text="暂无 Markdown 文件"
    >
      <el-table-column label="文件名" min-width="260">
        <template #default="{ row }: { row: SourceDocumentResponse }">
          <div class="documents-page__title">{{ row.title }}</div>
          <div class="documents-page__id">{{ row.documentId }}</div>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="120">
        <template #default="{ row }: { row: SourceDocumentResponse }">
          <el-tag :type="statusTagType(row.importStatus)" effect="dark">{{ statusText(row.importStatus) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="题目数" width="100">
        <template #default="{ row }: { row: SourceDocumentResponse }">
          {{ row.questionCount }}
        </template>
      </el-table-column>
      <el-table-column label="导入时间" width="180">
        <template #default="{ row }: { row: SourceDocumentResponse }">
          {{ formatDateTime(row.createdAt) }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="120" align="right">
        <template #default="{ row }: { row: SourceDocumentResponse }">
          <el-button
            type="danger"
            plain
            :icon="DeleteIcon"
            :loading="deletingId === row.documentId"
            :disabled="isImportActive(row.importStatus)"
            @click="handleDelete(row)"
          >
            删除
          </el-button>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Delete as DeleteIcon, Upload as UploadIcon } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { showApiError } from '@/api/http'
import * as importApi from '@/api/import.api'
import type { UUID } from '@/types/api'
import type { ImportStatus } from '@/types/enums'
import type { SourceDocumentResponse } from '@/types/import'
import { formatDateTime } from '@/utils/datetime'

const documents = ref<SourceDocumentResponse[]>([])
const loading = ref(false)
const deletingId = ref<UUID | null>(null)

// 文档列表展示的是"导入来源"，不是题库本身；同一道题可能来自多份 Markdown。
onMounted(() => {
  loadDocuments()
})

async function loadDocuments() {
  loading.value = true
  try {
    documents.value = await importApi.listDocuments()
  } catch (err) {
    showApiError(err, '加载 Markdown 列表失败')
  } finally {
    loading.value = false
  }
}

async function handleDelete(document: SourceDocumentResponse) {
  try {
    // 删除 Markdown 来源时，后端会先解除来源和题目的关系；只有孤儿题目才会被真正删除。
    await ElMessageBox.confirm(
      `确定删除「${document.title}」吗？仅当题目没有其他 Markdown 来源时，对应题目才会一并删除。`,
      '删除 Markdown',
      {
        type: 'warning',
        confirmButtonText: '删除',
        cancelButtonText: '取消',
        confirmButtonClass: 'el-button--danger',
      },
    )
  } catch {
    return
  }

  deletingId.value = document.documentId
  try {
    await importApi.deleteDocument(document.documentId)
    ElMessage.success('已删除 Markdown')
    await loadDocuments()
  } catch (err) {
    showApiError(err, '删除 Markdown 失败')
  } finally {
    deletingId.value = null
  }
}

function isImportActive(status: ImportStatus) {
  return status === 'PENDING' || status === 'PROCESSING'
}

function statusTagType(status: ImportStatus) {
  switch (status) {
    case 'COMPLETED':
      return 'success'
    case 'FAILED':
      return 'danger'
    case 'PROCESSING':
      return ''
    default:
      return 'info'
  }
}

function statusText(status: ImportStatus) {
  switch (status) {
    case 'PENDING':
      return '等待中'
    case 'PROCESSING':
      return '处理中'
    case 'COMPLETED':
      return '已完成'
    case 'FAILED':
      return '失败'
  }
}
</script>
