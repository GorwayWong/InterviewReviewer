<template>
  <el-container class="practice-page">
    <el-aside width="250px" class="practice-page__aside">
      <TopicTree
        :tree="topicStore.tree"
        :selected-topic-id="topicStore.selectedTopicId"
        :loading="topicStore.loading"
        @update:selected-topic-id="topicStore.setSelectedTopicId"
        @select="handleTopicSelect"
      />
    </el-aside>

    <el-main class="practice-page__main">
      <div class="practice-page__toolbar">
        <div v-if="practiceStore.session?.plan" class="practice-page__plan-chip">
          <span>{{ practiceStore.session.plan.topicName }}</span>
          <strong>Day {{ practiceStore.session.dayNumber }}</strong>
          <em>已做 {{ practiceStore.session.topicReviewedCards }} / {{ practiceStore.session.topicTotalCards }} 题</em>
        </div>
        <div v-else class="practice-page__plan-chip practice-page__plan-chip--muted">
          <span>今日计划</span>
          <strong>未创建</strong>
        </div>
        <div class="practice-page__toolbar-actions">
          <el-button
            :icon="RefreshIcon"
            circle
            title="刷新练习进度"
            :loading="practiceStore.loading"
            @click="handleRefresh"
          />
          <el-button
            v-if="practiceStore.hasPlan"
            :icon="SwitchIcon"
            plain
            @click="openTopicPanel"
          >
            切换主题
          </el-button>
          <router-link to="/upload">
            <el-button type="primary" plain>导入笔记</el-button>
          </router-link>
        </div>
      </div>

      <div v-loading="practiceStore.loading" class="practice-page__card-area">
        <TopicPlanPicker
          v-if="!practiceStore.hasPlan"
          class="glass-card"
          :topics="topicOptions"
          :selected-topic-id="selectedPlanTopicId"
          :duration="practiceStore.selectedDuration"
          :duration-options="durationOptions"
          :loading="topicStore.loading"
          :submitting="practiceStore.submitting"
          @select-topic="handlePlanTopicSelect"
          @change-duration="practiceStore.setSelectedDuration"
          @submit="handleCreatePlan"
        />

        <section v-else-if="practiceStore.isCompleted" class="practice-complete glass-card">
          <div class="practice-complete__mark">完成</div>
          <h2>今日已完成计划</h2>
          <p>
            已处理 {{ practiceStore.session?.completedCount ?? 0 }} / {{ practiceStore.session?.totalCount ?? 0 }} 题，
            旧题积压 {{ practiceStore.session?.dueBacklogCount ?? 0 }} 道。
          </p>
          <div class="practice-complete__actions">
            <el-button
              type="primary"
              size="large"
              :icon="ArrowRightIcon"
              :loading="practiceStore.submitting"
              @click="handleAdvanceDay"
            >
              继续下一天
            </el-button>
            <el-button plain :loading="practiceStore.submitting" @click="handleResetPlan">
              重置进度
            </el-button>
          </div>
        </section>

        <template v-else-if="practiceStore.currentItem">
          <div class="practice-page__status glass-panel-light">
            <div class="practice-page__status-main">
              <span>第 {{ practiceStore.session?.position }} / {{ practiceStore.session?.totalCount }} 题</span>
              <el-tag
                size="small"
                :type="practiceStore.currentItem.itemType === 'DUE' ? 'danger' : 'success'"
                effect="dark"
              >
                {{ practiceStore.currentItem.itemType === 'DUE' ? '到期旧题' : '今日新题' }}
              </el-tag>
              <span>旧题积压 {{ practiceStore.session?.dueBacklogCount ?? 0 }}</span>
              <span>新题 {{ practiceStore.session?.todayNewCompleted ?? 0 }} / {{ practiceStore.session?.todayNewTotal ?? 0 }}</span>
            </div>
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
                plain
                :disabled="practiceStore.submitting"
                @click="handleResetPlan"
              >
                重置进度
              </el-button>
            </div>
          </div>
          <ReviewCard
            :question="practiceStore.currentItem.question"
            :review-card="practiceStore.currentItem.reviewCard"
            :answer-visible="practiceStore.answerVisible"
          />
        </template>

        <el-empty v-else-if="!practiceStore.loading" description="暂无可复习的题卡">
          <router-link to="/upload">
            <el-button type="primary">去导入笔记</el-button>
          </router-link>
        </el-empty>
      </div>

      <div v-if="practiceStore.currentItem" class="practice-page__bottombar">
        <div class="practice-page__bottombar-inner practice-page__bottombar-inner--plan">
          <div class="practice-page__nav-group">
            <el-button
              v-if="practiceStore.canSkipCurrent"
              :icon="ArrowRightIcon"
              :loading="practiceStore.submitting"
              @click="handleSkipDue"
            >
              跳过旧题 <span class="shortcut-hint">→</span>
            </el-button>
          </div>

          <div class="practice-page__action-group">
            <el-button
              v-if="!practiceStore.answerVisible"
              type="primary"
              size="large"
              @click="practiceStore.showAnswer()"
            >
              显示答案 <kbd>Space</kbd>
            </el-button>
            <GradeButtons
              v-else
              :loading="practiceStore.submitting"
              @grade="handleGrade"
            />
          </div>

          <div class="practice-page__queue-meter">
            <el-progress
              :percentage="queueProgress"
              :stroke-width="8"
              :show-text="false"
            />
          </div>
        </div>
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

      <el-drawer
        v-model="topicPanelVisible"
        title="切换主题"
        size="440px"
        class="practice-topic-drawer"
      >
        <TopicPlanPicker
          compact
          :topics="topicOptions"
          :selected-topic-id="selectedPlanTopicId"
          :duration="practiceStore.selectedDuration"
          :duration-options="durationOptions"
          :loading="topicStore.loading"
          :submitting="practiceStore.submitting"
          :current-topic-id="practiceStore.session?.plan?.topicId"
          :current-duration="practiceStore.session?.plan?.durationDays"
          title="选择主题"
          :subtitle="practiceStore.session?.plan?.topicName ? `当前：${practiceStore.session.plan.topicName}` : ''"
          @select-topic="handlePlanTopicSelect"
          @change-duration="practiceStore.setSelectedDuration"
          @submit="handleSubmitPlan"
        />
      </el-drawer>
    </el-main>
  </el-container>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  ArrowRight as ArrowRightIcon,
  Edit as EditIcon,
  Refresh as RefreshIcon,
  Switch as SwitchIcon,
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { showApiError } from '@/api/http'
import GradeButtons from '@/components/practice/GradeButtons.vue'
import ReviewCard from '@/components/practice/ReviewCard.vue'
import TopicPlanPicker from '@/components/practice/TopicPlanPicker.vue'
import TopicTree from '@/components/topic/TopicTree.vue'
import { usePracticeStore } from '@/stores/practice.store'
import { useTopicStore } from '@/stores/topic.store'
import { usePracticeShortcuts } from '@/composables/usePracticeShortcuts'
import type { UUID } from '@/types/api'
import type { MemoryGrade } from '@/types/enums'
import type { TopicNode } from '@/types/topic'

// ── 练习主页面 ──
// 这是整个应用的核心页面，承载「计划模式刷题」的完整交互。
//
// 页面三栏布局：
//   左侧：主题树（TopicTree）— 浏览题库主题，点击可创建/切换计划
//   中间：主内容区
//     - 无计划时：TopicPlanPicker（选择主题+天数，点「开始刷题」）
//     - 刷题中：ReviewCard（题面+答案）+ 底部操作栏（显示答案/评分按钮）
//     - 完成时：今日计划完成提示 + 「继续下一天」按钮
//     - 空态：无题可练，引导去导入笔记
//   右侧工具栏：计划状态标签 + 刷新/切换主题/导入按钮
//
// 键盘快捷键：由 usePracticeShortcuts composable 绑定，映射 Space/A/S/D/F/→

const topicStore = useTopicStore()
const practiceStore = usePracticeStore()

// ── 局部状态 ──

const answerDialogVisible = ref(false)   // 修改答案弹窗
const topicPanelVisible = ref(false)     // 侧边切换主题抽屉
const answerDraft = ref('')             // 修改答案时的草稿文本
const selectedPlanTopicId = ref<UUID | ''>('')  // 计划选择器中当前选中的主题
const durationOptions = [5, 10, 15, 20, 25, 30]

/**
 * 将主题树（多级嵌套）展平为一维数组。
 * 每个节点附带 depth（缩进层级）和 path（完整路径字符串），
 * 供 TopicPlanPicker 显示。
 */
const topicOptions = computed(() => flattenTopics(topicStore.tree))

/**
 * 当日队列完成进度百分比。
 * completedCount / totalCount × 100。
 */
const queueProgress = computed(() => {
  const session = practiceStore.session
  if (!session?.totalCount) return 0
  return Math.round((session.completedCount / session.totalCount) * 100)
})

// ═══════ 生命周期 ═══════

/** 页面挂载：并行加载主题树和练习 session */
onMounted(async () => {
  try {
    await Promise.all([topicStore.loadTree(), practiceStore.loadSession()])
    selectedPlanTopicId.value = practiceStore.session?.plan?.topicId
      ?? topicStore.selectedTopicId
      ?? ''
  } catch (err) {
    showApiError(err, '加载失败')
  }
})

// ═══════ 键盘快捷键 ═══════

// 注册快捷键，回调内部不二次检查 submitting（store 的 action 内部已有守卫）。
// answerVisible 控制行为：答案隐藏时 Space 显示答案，答案可见时 A/S/D/F 评分。
usePracticeShortcuts(
  computed(() => practiceStore.answerVisible),
  {
    showAnswer: () => { if (!practiceStore.answerVisible && practiceStore.currentItem) practiceStore.showAnswer() },
    skipDue: () => { if (practiceStore.canSkipCurrent) handleSkipDue() },
    gradeAgain: () => { if (practiceStore.answerVisible) handleGrade('AGAIN') },
    gradeHard: () => { if (practiceStore.answerVisible) handleGrade('HARD') },
    gradeGood: () => { if (practiceStore.answerVisible) handleGrade('GOOD') },
    gradeEasy: () => { if (practiceStore.answerVisible) handleGrade('EASY') },
  },
)

// ═══════ 主题树工具 ═══════

/**
 * 递归展平多级主题树。
 * @returns 一维数组 [{ id, name, depth, path }, ...]
 */
function flattenTopics(nodes: TopicNode[], depth = 0, parents: string[] = []): Array<{
  id: UUID
  name: string
  depth: number
  path: string
}> {
  return nodes.flatMap((node) => [
    { id: node.id, name: node.name, depth, path: [...parents, node.name].join(' / ') },
    ...flattenTopics(node.children, depth + 1, [...parents, node.name]),
  ])
}

// ═══════ 主题交互 ═══════

/**
 * 左侧主题树点击事件。
 * 如果有现有计划 → 展开切换主题抽屉；如果选中了当前计划的主题 → 回填当前天数。
 */
function handleTopicSelect(topicId: UUID) {
  selectedPlanTopicId.value = topicId
  if (practiceStore.hasPlan && topicId) {
    if (topicId === practiceStore.session?.plan?.topicId) {
      practiceStore.setSelectedDuration(practiceStore.session!.plan!.durationDays)
    }
    topicPanelVisible.value = true
  }
  ;(document.activeElement as HTMLElement)?.blur()
}

/** 刷新：重新加载主题树和 session */
async function handleRefresh() {
  try {
    await Promise.all([topicStore.loadTree(), practiceStore.loadSession()])
  } catch (err) {
    showApiError(err, '刷新失败')
  }
}

/** 计划选择器中点击某个主题 */
function handlePlanTopicSelect(topicId: UUID) {
  selectedPlanTopicId.value = topicId
  topicStore.setSelectedTopicId(topicId)
}

/**
 * 打开切换主题侧边抽屉。
 * 回填当前 plan 的 topicId 和 durationDays。
 */
function openTopicPanel() {
  selectedPlanTopicId.value = practiceStore.session?.plan?.topicId
    ?? topicStore.selectedTopicId
    ?? ''
  if (practiceStore.session?.plan) {
    practiceStore.setSelectedDuration(practiceStore.session.plan.durationDays)
  }
  topicPanelVisible.value = true
}

// ═══════ 计划操作 ═══════

/**
 * 创建新计划（无现有计划时）。
 * 调 practiceStore.createPlan() → 新 session 返回 → UI 自动切换到刷题模式。
 */
async function handleCreatePlan() {
  if (!selectedPlanTopicId.value) return
  try {
    await practiceStore.createPlan(selectedPlanTopicId.value)
    topicPanelVisible.value = false
    ElMessage.success('计划已创建')
  } catch (err) {
    showApiError(err, '创建计划失败')
  }
}

/**
 * 提交主题切换。
 * 同一主题 → reschedulePlan（仅改天数）；不同主题 → createPlan（新建计划，自动归档旧计划）。
 */
async function handleSubmitPlan() {
  if (!selectedPlanTopicId.value) return
  const isSameTopic = selectedPlanTopicId.value === practiceStore.session?.plan?.topicId
  try {
    if (isSameTopic) {
      await practiceStore.reschedulePlan(practiceStore.selectedDuration)
      topicPanelVisible.value = false
      ElMessage.success('天数已修改')
    } else {
      await practiceStore.createPlan(selectedPlanTopicId.value)
      topicPanelVisible.value = false
      ElMessage.success('已切换主题')
    }
  } catch (err) {
    showApiError(err, isSameTopic ? '修改天数失败' : '切换主题失败')
  }
}

// ═══════ 答案编辑 ═══════

/** 打开修改答案弹窗，回填当前题目的答案 */
function openAnswerEditor() {
  answerDraft.value = practiceStore.currentItem?.question.answerMd ?? ''
  answerDialogVisible.value = true
}

/** 保存答案草稿：调 store.updateCurrentAnswer → store 内更新 session.currentItem.question */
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

// ═══════ 评分 / 跳过 / 推进 ═══════

/**
 * 提交记忆评分（AGAIN/HARD/GOOD/EASY）。
 * 调 practiceStore.reviewCurrent(grade) → 后端 FSRS 调度 → 返回新 session。
 */
async function handleGrade(grade: MemoryGrade) {
  try {
    await practiceStore.reviewCurrent(grade)
  } catch (err) {
    showApiError(err, '提交评分失败')
  }
}

/**
 * 跳过当前到期旧题。
 * 仅 DUE 类型可跳过，NEW 类型必须评分。
 */
async function handleSkipDue() {
  try {
    await practiceStore.skipCurrent()
    ElMessage.info('今日已跳过这道旧题')
  } catch (err) {
    showApiError(err, '跳过失败')
  }
}

/**
 * 完成当天所有题后，进入下一天。
 * 后端推进 currentDayNumber +1，生成新队列。
 */
async function handleAdvanceDay() {
  try {
    await practiceStore.advanceDay()
  } catch (err) {
    showApiError(err, '继续下一天失败')
  }
}

/**
 * 重置计划进度。
 * 先确认弹窗 → 调 resetPlan → 所有复习卡状态清零（stability/difficulty/dueAt），
 * 历史 ReviewLog 保留。
 */
async function handleResetPlan() {
  if (!practiceStore.session?.plan) return
  try {
    await ElMessageBox.confirm('重置后该主题的刷题进度会从第一天开始，历史复习日志仍会保留。', '重置进度', {
      type: 'warning',
      confirmButtonText: '重置',
      cancelButtonText: '取消',
      confirmButtonClass: 'el-button--danger',
    })
  } catch {
    return
  }
  try {
    await practiceStore.resetPlan()
    ElMessage.success('进度已重置')
  } catch (err) {
    showApiError(err, '重置失败')
  }
}
</script>
