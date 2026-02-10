<template>
  <header class="top-bar">
    <div class="brand" @click="goToUpload" style="cursor: pointer">
      <img
        class="brand-logo"
        src="/labelable_user_page_logo.png"
        alt="LabeLable 로고"
      />
      <div>
        <div class="brand-title">LabeLable</div>
        <div class="brand-subtitle">수출용 라벨 규제 진단</div>
      </div>
    </div>

    <nav class="step-nav">
      <button
        v-for="step in steps"
        :key="step.path"
        class="step-nav-item"
        :class="{
          active: step.path === route.path,
          disabled: step.disabled && step.path !== route.path,
        }"
        :disabled="step.disabled && step.path !== route.path"
        @click="() => handleStepClick(step)"
      >
        {{ step.label }}
      </button>
    </nav>

    <nav class="user-links">
      <router-link to="/user" class="user-link">사용자</router-link>
      <a href="#" @click.prevent="handleLogout">로그아웃</a>
    </nav>
  </header>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, watch } from "vue";
import { useRoute, useRouter } from "vue-router";

const router = useRouter();
const route = useRoute();

const progress = reactive({
  projectId: null,
  pipelineId: null,
  reportId: null,
  finalReportId: null,
  labelJobId: null,
});

const syncProgress = () => {
  progress.projectId = sessionStorage.getItem("currentProjectId");
  progress.pipelineId = sessionStorage.getItem("currentPipelineId");
  progress.reportId = sessionStorage.getItem("currentReportId");
  progress.finalReportId = sessionStorage.getItem("currentFinalReportId");
  progress.labelJobId = sessionStorage.getItem("currentLabelJobId");
};

onMounted(() => {
  syncProgress();
  window.addEventListener("storage", syncProgress);
});

onBeforeUnmount(() => {
  window.removeEventListener("storage", syncProgress);
});

watch(
  () => route.fullPath,
  () => {
    syncProgress();
  }
);

const steps = computed(() => [
  { label: "업로드", path: "/upload", disabled: false },
  { label: "정합 보고서", path: "/review", disabled: !progress.projectId },
  {
    label: "결과",
    path: "/results",
    disabled: !(progress.projectId && progress.pipelineId),
  },
  {
    label: "최종 보고서",
    path: "/report",
    disabled: !(
      progress.reportId || progress.finalReportId || progress.labelJobId
    ),
  },
]);

const goToUpload = () => {
  router.push("/upload");
};

const handleStepClick = (step) => {
  if (step.path === route.path) return;
  if (step.disabled) return;
  router.push(step.path);
};

const handleLogout = () => {
  localStorage.removeItem("token");
  sessionStorage.removeItem("currentPipelineId");
  sessionStorage.removeItem("currentProjectId");
  sessionStorage.removeItem("currentReportId");
  sessionStorage.removeItem("currentFinalReportId");
  sessionStorage.removeItem("currentLabelJobId");
  sessionStorage.removeItem("analysisPipelineId");
  sessionStorage.removeItem("analysisChecklistResult");
  localStorage.removeItem("currentPipelineId");
  localStorage.removeItem("currentProjectId");
  localStorage.removeItem("currentReportId");
  localStorage.removeItem("currentFinalReportId");
  localStorage.removeItem("currentLabelJobId");
  router.push("/login");
};
</script>
