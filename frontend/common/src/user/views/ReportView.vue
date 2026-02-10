<template>
  <div class="report-view">
    <div v-if="loading" class="report-loading">보고서를 불러오는 중...</div>
    <div v-else-if="error" class="report-error">{{ error }}</div>
    <iframe
      v-else-if="pdfUrl"
      class="pdf-frame-full"
      :src="pdfUrl"
      title="보고서 PDF"
    ></iframe>
    <div v-else class="report-empty">보고서가 없습니다.</div>
  </div>
</template>

<script setup>
import { onMounted, onBeforeUnmount, ref } from "vue";
import { useRoute } from "vue-router";
import { labelJobReportAPI, translationAPI } from "../services/api";

const route = useRoute();
const loading = ref(false);
const error = ref("");
const pdfUrl = ref("");
const objectUrl = ref("");
const jobId = ref(
  route.query.jobId || sessionStorage.getItem("currentLabelJobId") || ""
);
const projectId =
  route.query.projectId || sessionStorage.getItem("currentProjectId");

const resolveJobId = async () => {
  if (jobId.value) return jobId.value;
  if (!projectId) return null;
  try {
    const statusRes = await translationAPI.getStatus(projectId);
    const statusData = statusRes?.data || {};
    const found =
      statusData.labelJobId ||
      statusData.label_job_id ||
      statusData.data?.labelJobId ||
      statusData.data?.label_job_id;
    if (found) {
      jobId.value = found;
      sessionStorage.setItem("currentLabelJobId", found);
    }
    return found;
  } catch (err) {
    console.warn("LabelJob 상태 조회 실패:", err);
    return null;
  }
};

const fetchReport = async () => {
  loading.value = true;
  error.value = "";
  try {
    const resolvedJobId = await resolveJobId();
    if (!resolvedJobId) {
      throw new Error("Label Job ID를 찾을 수 없습니다.");
    }

    // 1) JSON 보고서 생성 (report_id 확보)
    const res = await labelJobReportAPI.generateReport(resolvedJobId);
    const finalId =
      res?.report_id || res?.reportId || res?.data?.report_id || null;
    if (finalId) {
      sessionStorage.setItem("currentFinalReportId", finalId);
      sessionStorage.setItem("currentReportId", finalId);
    }

    // 2) PDF 다운로드
    const blob = await labelJobReportAPI.downloadPdf(resolvedJobId);
    const url = URL.createObjectURL(
      new Blob([blob], { type: "application/pdf" })
    );
    objectUrl.value = url;
    pdfUrl.value = url;
  } catch (err) {
    console.error("보고서 로드 실패:", err);
    error.value =
      err?.response?.data?.message || err?.message || "보고서를 불러오지 못했습니다.";
  } finally {
    loading.value = false;
  }
};

onMounted(() => {
  fetchReport();
});

onBeforeUnmount(() => {
  if (objectUrl.value) {
    URL.revokeObjectURL(objectUrl.value);
  }
});
</script>
