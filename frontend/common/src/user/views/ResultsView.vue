<template>
  <div class="results-page">
    <div class="tag-actions-row">
      <div class="tag-bar">
        <div
          v-for="tag in tags"
          :key="tag.label"
          :class="[
            'tag-chip',
            tag.tone,
            selectedTag === tag.label && 'tag-chip-active',
          ]"
          @mouseenter="hoverTag = tag.label"
          @mouseleave="hoverTag = null"
          @click="toggleTag(tag.label)"
        >
          {{ tag.label }}
        </div>
      </div>
      <button class="primary-btn" @click="openChecklist" :disabled="loading">
        보고서 확인하기
      </button>
    </div>
    <main class="layout">
      <LeftPanel
        :canonical-data="canonicalData"
        :hovered-link="hoveredLink"
        :selected-tag="selectedTag"
        :hover-tag="hoverTag"
        :selected-link="selectedLink"
        :loading="leftLoading"
        @hover-link="setHoverLink"
        @leave-link="clearHoverLink"
        @select-link="setSelectedLink"
      />
      <CenterPanel
        :translation-data="translationData"
        :hovered-link="hoveredLink"
        :selected-tag="selectedTag"
        :hover-tag="hoverTag"
        :selected-link="selectedLink"
        :loading="centerLoading"
        @hover-link="setHoverLink"
        @leave-link="clearHoverLink"
        @select-link="setSelectedLink"
      />
      <RightPanel
        :diagnosis-data="diagnosisData"
        :hovered-link="hoveredLink"
        :selected-tag="selectedTag"
        :hover-tag="hoverTag"
        :selected-link="selectedLink"
        :loading="rightLoading"
        @hover-link="setHoverLink"
        @leave-link="clearHoverLink"
        @select-link="setSelectedLink"
        @apply-patch="handleApplyPatch"
      />
    </main>
    <transition name="slide-in">
      <div v-if="showChecklist" class="checklist-drawer">
        <div class="checklist-header">
          <div class="checklist-title">보고서 생성 전 확인</div>
          <button class="ghost-btn" @click="closeChecklist">닫기</button>
        </div>
        <div class="checklist-items">
          <label v-for="item in checklist" :key="item.id" class="check-item">
            <input type="checkbox" v-model="item.checked" />
            <span>{{ item.label }}</span>
          </label>
        </div>
        <div class="checklist-actions">
          <button
            class="primary-btn"
            @click="createReport"
            :disabled="reportLoading"
          >
            {{ reportLoading ? "생성 중..." : "보고서 생성하기" }}
          </button>
        </div>
      </div>
    </transition>
  </div>
</template>
<script setup>
import { ref, onMounted } from "vue";
import { useRouter, useRoute } from "vue-router";
import {
  translationAPI,
  reportAPI,
  labelJobReportAPI,
} from "../services/api";
import LeftPanel from "../components/LeftPanel.vue";
import CenterPanel from "../components/CenterPanel.vue";
import RightPanel from "../components/RightPanel.vue";
const router = useRouter();
const route = useRoute();
const hoveredLink = ref(null);
const selectedTag = ref(null);
const hoverTag = ref(null);
const selectedLink = ref(null);
const showChecklist = ref(false);
const reportLoading = ref(false);
const loading = ref(false);
const checklist = ref([
  { id: 1, label: "원본/번역 데이터 검토 완료", checked: false },
  { id: 2, label: "진단 결과 확인", checked: false },
  { id: 3, label: "자동 수정 여부 확인", checked: false },
]);
// ✅ 각 패널별 로딩 상태
const leftLoading = ref(true);
const centerLoading = ref(true);
const rightLoading = ref(true);
const canonicalData = ref(null);
const translationData = ref(null);
const diagnosisData = ref(null);
const pipelineId = ref(null);
const labelJobId = ref(
  sessionStorage.getItem("currentLabelJobId") || route.query.labelJobId || null
);
const tags = [
  { label: "일반 정보", tone: "chip-neutral" },
  { label: "영양 · 단위", tone: "chip-nutrition" },
  { label: "알레르겐", tone: "chip-warn" },
  { label: "첨가물 · 코드", tone: "chip-amber" },
  { label: "표기 · 기한", tone: "chip-shelflife" },
  { label: "원산지 · 공장", tone: "chip-origin" },
];
// ✅ 자동 수정 핸들러
const handleApplyPatch = async (payload) => {
  console.log("🔧 자동 수정 요청:", payload);
  try {
    // translationData 업데이트
    if (translationData.value && translationData.value.fields) {
      const fieldPath = payload.fieldPath;
      const newValue = payload.newValue;
      // 필드 경로를 따라가며 업데이트
      const parts = fieldPath.split(".");
      let target = translationData.value.fields;
      for (let i = 0; i < parts.length - 1; i++) {
        if (!target[parts[i]]) {
          console.error("필드 경로를 찾을 수 없습니다:", parts[i]);
          return;
        }
        target = target[parts[i]];
      }
      const lastKey = parts[parts.length - 1];
      target[lastKey] = newValue;
      console.log("✅ 자동 수정 완료:", fieldPath, "→", newValue);
      alert(`자동 수정이 적용되었습니다: ${fieldPath}`);
    }
  } catch (error) {
    console.error("❌ 자동 수정 실패:", error);
    alert("자동 수정에 실패했습니다.");
  }
};
onMounted(async () => {
  const projectId =
    route.query.projectId || sessionStorage.getItem("currentProjectId");
  const targetCountry = route.query.country || "US";
  if (!projectId) {
    alert("프로젝트 정보를 찾을 수 없습니다.");
    router.push("/");
    return;
  }
  try {
    loading.value = true;
    // 1. 번역 & 진단 시작
    const startResponse = await translationAPI.startTranslation(
      projectId,
      targetCountry
    );
    console.log("🔍 번역 시작 응답:", startResponse);
    if (startResponse.success) {
      pipelineId.value = startResponse.data.pipelineId;
      sessionStorage.setItem("currentPipelineId", pipelineId.value);
      if (startResponse.data.labelJobId || startResponse.data.label_job_id) {
        labelJobId.value =
          startResponse.data.labelJobId || startResponse.data.label_job_id;
        sessionStorage.setItem("currentLabelJobId", labelJobId.value);
      }
      // 2. 3개 패널 데이터 병렬 로딩
      const [canonicalRes, translationRes, diagnosisRes] = await Promise.all([
        translationAPI
          .getCanonical(projectId)
          .finally(() => (leftLoading.value = false)),
        translationAPI
          .getTranslation(projectId)
          .finally(() => (centerLoading.value = false)),
        translationAPI
          .getDiagnosis(projectId)
          .finally(() => (rightLoading.value = false)),
      ]);
      console.log("📊 API 응답 확인:");
      console.log("1. canonicalRes:", canonicalRes);
      console.log("2. translationRes:", translationRes);
      console.log("3. diagnosisRes:", diagnosisRes);
      if (canonicalRes.success) {
        const canonical = canonicalRes.data.canonical || canonicalRes.data;
        canonicalData.value = canonical;
        console.log("✅ canonicalData 설정:", canonical);
        console.log(
          "   - fields keys:",
          canonical?.fields ? Object.keys(canonical.fields) : "없음"
        );
      }
      if (translationRes.success) {
        const translation =
          translationRes.data.translation || translationRes.data;
        translationData.value = translation;
        console.log("✅ translationData 설정:", translation);
        console.log(
          "   - fields keys:",
          translation?.fields ? Object.keys(translation.fields) : "없음"
        );
        // ✅ 번역 데이터 검증
        if (translation?.fields) {
          const keys = Object.keys(translation.fields);
          const hasKorean = keys.some((key) => /[ㄱ-ㅎ|ㅏ-ㅣ|가-힣]/.test(key));
          if (hasKorean) {
            console.warn(
              "⚠️ 번역 데이터에 한글 키가 포함되어 있습니다:",
              keys.filter((key) => /[ㄱ-ㅎ|ㅏ-ㅣ|가-힣]/.test(key))
            );
          } else {
            console.log("✅ 번역 데이터가 영문으로 변환됨");
          }
        }
      }
      if (diagnosisRes.success) {
        const diagnosis = diagnosisRes.data.diagnosis || diagnosisRes.data;
        diagnosisData.value = diagnosis;
        console.log("✅ diagnosisData 설정:", diagnosis);
        console.log("   - results count:", diagnosis?.results?.length || 0);
      }
    } else {
      throw new Error(startResponse.error || "번역 & 진단 실패");
    }
  } catch (error) {
    console.error("❌ 번역 & 진단 실패:", error);
    alert("번역 및 진단 중 오류가 발생했습니다: " + error.message);
  } finally {
    loading.value = false;
  }
});
const toggleTag = (tag) => {
  selectedTag.value = selectedTag.value === tag ? null : tag;
};
const setHoverLink = (payload) => {
  hoveredLink.value = payload;
};
const clearHoverLink = () => {
  hoveredLink.value = null;
};
const setSelectedLink = (payload) => {
  if (selectedLink.value && selectedLink.value.linkId === payload.linkId) {
    selectedLink.value = null;
    return;
  }
  selectedLink.value = payload;
};
const openChecklist = () => {
  showChecklist.value = true;
};
const closeChecklist = () => {
  showChecklist.value = false;
};
const createReport = async () => {
  const projectId =
    route.query.projectId || sessionStorage.getItem("currentProjectId");
  if (!pipelineId.value || !projectId) {
    alert("프로젝트 정보를 찾을 수 없습니다.");
    return;
  }
  if (!labelJobId.value) {
    try {
      const statusRes = await translationAPI.getStatus(projectId);
      const statusData = statusRes?.data || {};
      labelJobId.value =
        statusData.labelJobId ||
        statusData.label_job_id ||
        statusData.data?.labelJobId ||
        statusData.data?.label_job_id;
      if (labelJobId.value) {
        sessionStorage.setItem("currentLabelJobId", labelJobId.value);
      }
    } catch (err) {
      console.warn("LabelJob ID 조회 실패:", err);
    }
  }
  if (!labelJobId.value) {
    alert("Label Job ID를 찾을 수 없습니다.");
    return;
  }
  reportLoading.value = true;
  try {
    const response = await labelJobReportAPI.generateReport(labelJobId.value);
    const reportId =
      response.report_id || response.reportId || response.data?.report_id;
    if (reportId) {
      sessionStorage.setItem("currentFinalReportId", reportId);
      sessionStorage.setItem("currentReportId", reportId);
    }
    sessionStorage.setItem("currentLabelJobId", labelJobId.value);
    router.push({
      path: "/report",
      query: { projectId, pipelineId: pipelineId.value, jobId: labelJobId.value, finalId: reportId },
    });
  } catch (error) {
    console.error("❌ 보고서 생성 실패:", error);
    alert("보고서 생성 중 오류가 발생했습니다.");
  } finally {
    reportLoading.value = false;
  }
};
</script>
