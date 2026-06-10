import { onMounted, onUnmounted, type Ref } from 'vue'

// ── 刷题键盘快捷键 ──
// 绑定到全局 keydown 事件，在输入框聚焦时不触发。
// 快捷键映射：
//   Space     → 显示答案（题面可见时）
//   A         → 评分「忘记了」(AGAIN)（答案可见时）
//   S         → 评分「困难」(HARD)
//   D         → 评分「想起」(GOOD)
//   F         → 评分「秒会」(EASY)
//   ArrowRight → 跳过到期旧题（仅 DUE 类型）
//
// 注意：快捷键回调内部不再二次检查 submitting（已由 practiceStore 的 action 内部守卫），
// 但业务上仍依赖 answerVisible 做分级启用的判断。

export interface PracticeShortcuts {
  showAnswer: () => void
  skipDue?: () => void
  gradeAgain: () => void
  gradeHard: () => void
  gradeGood: () => void
  gradeEasy: () => void
}

/**
 * 注册/卸载键盘快捷键。
 * @param answerVisible  响应式 ref，答案是否可见（切换快捷键行为）
 * @param shortcuts      所有快捷键回调函数
 */
export function usePracticeShortcuts(
  answerVisible: Ref<boolean>,
  shortcuts: PracticeShortcuts,
) {
  function onKeyDown(e: KeyboardEvent) {
    // 输入框内不触发快捷键，避免打字时误触
    const tag = (e.target as HTMLElement)?.tagName
    if (tag === 'INPUT' || tag === 'TEXTAREA') return

    switch (e.code) {
      case 'Space':
        e.preventDefault()
        if (!answerVisible.value) shortcuts.showAnswer()
        break
      case 'ArrowRight':
        e.preventDefault()
        shortcuts.skipDue?.()
        break
      case 'KeyA':
        e.preventDefault()
        if (answerVisible.value) shortcuts.gradeAgain()
        break
      case 'KeyS':
        e.preventDefault()
        if (answerVisible.value) shortcuts.gradeHard()
        break
      case 'KeyD':
        e.preventDefault()
        if (answerVisible.value) shortcuts.gradeGood()
        break
      case 'KeyF':
        e.preventDefault()
        if (answerVisible.value) shortcuts.gradeEasy()
        break
    }
  }

  onMounted(() => window.addEventListener('keydown', onKeyDown))
  onUnmounted(() => window.removeEventListener('keydown', onKeyDown))
}
