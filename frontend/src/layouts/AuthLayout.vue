<template>
  <!--
    登录/注册页的专用布局。
    只包含一个居中卡片：顶部品牌标识（IR 图标 + 标题），下面由 <router-view> 渲染
    登录页或注册页表单。不使用 AppLayout 里的顶栏/侧栏导航，因为这些页面不需要
    全局导航，且用户尚未登录。
  -->
  <div class="auth-layout">
    <div class="auth-card-shell glass-panel-heavy">
      <div class="brand">
        <div class="brand-mark">IR</div>
        <div>
          <h1>InterReview</h1>
          <p>把面试笔记变成可复习的题卡</p>
        </div>
      </div>
      <router-view />
    </div>
  </div>
</template>
