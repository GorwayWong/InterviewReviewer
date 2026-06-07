<template>
  <el-container class="practice-page">
    <el-aside width="240px" class="practice-page__aside">
      <TopicTree
        :tree="topicStore.tree"
        :selected-topic-ids="topicStore.selectedTopicIds"
        :loading="topicStore.loading"
        @update:selected-topic-ids="topicStore.setSelectedTopicIds"
        @change="handleTopicChange"
      />
    </el-aside>

    <el-main class="practice-page__main">
      <div class="practice-page__toolbar">
        <el-switch
          v-model="practiceStore.includeNew"
          active-text="包含新题"
          @change="practiceStore.fetchNext()"
        />
        <el-button :icon="RefreshIcon" circle @click="practiceStore.fetchNext()" />
        <router-link to="/upload">
          <el-button type="primary" plain>导入笔记</el-button>
        </router-link>
      </div>

      <div v-loading="practiceStore.loading" class="practice-page__card-area">
        <template v-if="practiceStore.current">
          <div class="practice-page__status">
            <span>第 {{ practiceStore.current.position }} / {{ practiceStore.current.total }} 题</span>
            <div class="practice-page__question-tools">
              <el-button
                size="small"
                plain
                :icon="EditIcon"
                :disabled="practiceStore.submitting"
                @click="openAnswerEditor"
              >
                修改答案
              </el-button>
              <el-button
                size="small"
                type="danger"
                plain
                :icon="DeleteIcon"
                :loading="practiceStore.submitting && deleting"
                @click="handleDeleteQuestion"
              >
                删除题目
              </el-button>
            </div>
          </div>
          <ReviewCard
            :question="practiceStore.current.question"
            :review-card="practiceStore.current.reviewCard"
            :answer-visible="practiceStore.answerVisible"
          />
          <div class="practice-page__actions">
            <el-button
              v-if="!practiceStore.answerVisible"
              type="primary"
              size="large"
              @click="practiceStore.showAnswer()"
            >
              显示答案
            </el-button>
            <GradeButtons
              v-else
              :loading="practiceStore.submitting"
              @grade="handleGrade"
            />
          </div>
          <div class="practice-page__nav">
            <el-button
              :icon="ArrowLeftIcon"
              :disabled="!practiceStore.canGoPrevious || practiceStore.loading"
              @click="handlePrevious"
            >
              上一题
            </el-button>
            <el-button
              type="primary"
              plain
              :icon="ArrowRightIcon"
              :disabled="!practiceStore.canGoNext || practiceStore.loading"
              @click="handleNext"
            >
              下一题
            </el-button>
          </div>
        </template>

        <el-empty v-else-if="!practiceStore.loading" description="暂无可复习的题卡">
          <router-link to="/upload">
            <el-button type="primary">去导入笔记</el-button>
          </router-link>
        </el-empty>
      </div>

      <el-dialog v-model="answerDialogVisible" title="修改答案" width="640px">
        <el-input
          v-model="answerDraft"
          type="textarea"
          :rows="10"
          placeholder="输入这道题的答案"
        />
        <template #footer>
          <el-button @click="answerDialogVisible = false">取消</el-button>
          <el-button
            type="primary"
            :loading="practiceStore.submitting"
            :disabled="!answerDraft.trim()"
            @click="handleSaveAnswer"
          >
            保存
          </el-button>
        </template>
      </el-dialog>
    </el-main>
  </el-container>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onMounted } from 'vue'
import {
  ArrowLeft as ArrowLeftIcon,
  ArrowRight as ArrowRightIcon,
  Delete as DeleteIcon,
  Edit as EditIcon,
  Refresh as RefreshIcon,
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { showApiError } from '@/api/http'
import GradeButtons from '@/components/practice/GradeButtons.vue'
import ReviewCard from '@/components/practice/ReviewCard.vue'
import TopicTree from '@/components/topic/TopicTree.vue'
import { usePracticeStore } from '@/stores/practice.store'
import { useTopicStore } from '@/stores/topic.store'
import type { MemoryGrade } from '@/types/enums'

const topicStore = useTopicStore()
const practiceStore = usePracticeStore()
const answerDialogVisible = ref(false)
const answerDraft = ref('')
const deleting = ref(false)

onMounted(async () => {
  try {
    await Promise.all([topicStore.loadTree(), practiceStore.fetchNext()])
  } catch (err) {
    showApiError(err, '加载失败')
  }
})

function handleTopicChange() {
  practiceStore.fetchNext().catch((err) => showApiError(err))
}

function handlePrevious() {
  practiceStore.goPrevious().catch((err) => showApiError(err))
}

function handleNext() {
  practiceStore.goNext().catch((err) => showApiError(err))
}

function openAnswerEditor() {
  answerDraft.value = practiceStore.current?.question.answerMd ?? ''
  answerDialogVisible.value = true
}

async function handleSaveAnswer() {
  if (!answerDraft.value.trim()) return
  try {
    await practiceStore.updateCurrentAnswer(answerDraft.value.trim())
    answerDialogVisible.value = false
    ElMessage.success('答案已更新')
  } catch (err) {
    showApiError(err, '修改答案失败')
  }
}

async function handleDeleteQuestion() {
  if (!practiceStore.current) return
  try {
    await ElMessageBox.confirm('确定删除当前题目吗？删除后这张题卡将从刷题列表中移除。', '删除题目', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      confirmButtonClass: 'el-button--danger',
    })
  } catch {
    return
  }
  deleting.value = true
  try {
    await practiceStore.deleteCurrentQuestion()
    ElMessage.success('题目已删除')
  } catch (err) {
    showApiError(err, '删除题目失败')
  } finally {
    deleting.value = false
  }
}

async function handleGrade(grade: MemoryGrade) {
  try {
    await practiceStore.review(grade)
  } catch (err) {
    showApiError(err, '提交评分失败')
  }
}
</script>
