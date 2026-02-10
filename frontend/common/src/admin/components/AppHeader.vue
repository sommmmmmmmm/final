<template>
  <header class="header">
    <div class="header-left">
      <img 
        src="/logo.png" 
        alt="Labelable Logo" 
        class="header-logo" 
        @click="refreshPage" 
      />
      <div>
        <h1>Labelable Console</h1>
        <p>국가별 식품 라벨링 규제 관리</p>
      </div>
    </div>
    <div class="header-right">
      <button class="logout-btn" style="color:#58a6ff;">관리자</button>
      <button class="logout-btn" @click="logout">로그아웃</button>
    </div>
  </header>
</template>

<script setup>
function refreshPage() {
  window.location.reload()
}

function logout() {
  if (confirm('로그아웃 하시겠습니까?')) {
    localStorage.removeItem('token')
    localStorage.removeItem('role')
    localStorage.removeItem('userId')
    localStorage.removeItem('username')
    sessionStorage.removeItem('currentProjectId')
    sessionStorage.removeItem('currentPipelineId')
    sessionStorage.removeItem('currentReportId')
    window.location.href = '/login'
  }
}
</script>

<style>
/* Scoped styles removed to use global style.css */
</style>
