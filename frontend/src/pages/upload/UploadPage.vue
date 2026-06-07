<template>
  <div class="upload-page">
    <h2>导入 Markdown 笔记</h2>

    <el-form label-position="top" class="upload-page__form" @submit.prevent="handleImport">
      <el-form-item label="标题">
        <el-input
          v-model="importStore.title"
          placeholder="给这份笔记起个名字"
          maxlength="200"
          show-word-limit
        />
      </el-form-item>

      <el-form-item label="Markdown 内容">
        <div class="upload-page__source">
          <el-upload
            accept=".md,.markdown,.txt"
            :auto-upload="false"
            :show-file-list="false"
            :on-change="handleFileChange"
          >
            <el-button plain>选择 .md 文件</el-button>
          </el-upload>
          <span class="upload-page__hint">或直接在下方粘贴</span>
        </div>
        <el-input
          v-model="importStore.markdown"
          type="textarea"
          :rows="14"
          placeholder="在此粘贴 Markdown 内容..."
        />
      </el-form-item>

      <el-form-item v-if="hasMarkdown" label="预览">
        <el-card shadow="never" class="upload-page__preview">
          <MarkdownRenderer :source="importStore.markdown" />
        </el-card>
      </el-form-item>

      <el-form-item>
        <el-button
          type="primary"
          native-type="submit"
          :loading="importStore.submitting"
          :disabled="!canSubmit"
        >
          开始导入
        </el-button>
        <el-button @click="importStore.resetDraft()">重置</el-button>
      </el-form-item>
    </el-form>

    <ImportJobProgress :job="importStore.currentJob" />

    <div v-if="importStore.currentJob?.status === 'COMPLETED'" class="upload-page__done">
      <el-result icon="success" title="导入完成">
        <template #extra>
          <router-link to="/">
            <el-button type="primary">去练习</el-button>
          </router-link>
          <el-button @click="importStore.resetDraft()">继续导入</el-button>
        </template>
      </el-result>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { ElMessage, type UploadFile } from 'element-plus'

import { showApiError } from '@/api/http'
import MarkdownRenderer from '@/components/markdown/MarkdownRenderer.vue'
import ImportJobProgress from '@/components/upload/ImportJobProgress.vue'
import { useImportStore } from '@/stores/import.store'
import { MAX_MARKDOWN_FILE_SIZE } from '@/utils/constants'

const importStore = useImportStore()

const hasMarkdown = computed(() => importStore.markdown.trim().length > 0)
const canSubmit = computed(
  () => importStore.title.trim().length > 0 && hasMarkdown.value && !importStore.submitting && !importStore.polling,
)

onMounted(() => {
  importStore.restoreCurrentJob()
})

function handleFileChange(file: UploadFile) {
  const raw = file.raw
  if (!raw) return
  if (raw.size > MAX_MARKDOWN_FILE_SIZE) {
    ElMessage.warning('文件大小不能超过 2 MB')
    return
  }
  const reader = new FileReader()
  reader.onload = () => {
    importStore.markdown = reader.result as string
    if (!importStore.title) {
      importStore.title = raw.name.replace(/\.(md|markdown|txt)$/i, '')
    }
  }
  reader.readAsText(raw)
}

async function handleImport() {
  if (!canSubmit.value) return
  try {
    await importStore.importText()
    ElMessage.success('导入任务已提交')
  } catch (err) {
    showApiError(err, '导入失败')
  }
}
</script>
