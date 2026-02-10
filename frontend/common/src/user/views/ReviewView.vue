<template>
  <div class="review-wrap">
    <div class="review-card">
      <h2 class="review-title">병합 보고서</h2>
      <div v-if="loading" class="review-body">
        <p>{{ loadingMessage }}</p>
      </div>
      <div v-else-if="error" class="review-body">
        <p style="color: red">{{ error }}</p>
      </div>
      <div v-else-if="pdfUrl" class="review-body">
        <iframe :src="pdfUrl" width="100%" height="650px"></iframe>
      </div>
      <div class="review-actions">
        <button class="decline-btn" @click="goUpload" :disabled="saving">
          거절
        </button>
        <button class="primary-btn" @click="handleApprove" :disabled="saving">
          {{ saving ? "저장 중..." : "수락" }}
        </button>
      </div>
    </div>
  </div>
</template>
<script setup>
import { ref, onMounted, onBeforeUnmount } from "vue";
import { useRouter, useRoute } from "vue-router";
import { projectAPI, fastAPIAPI, labelDataAPI } from "../services/api";
const router = useRouter();
const route = useRoute();
const loading = ref(false);
const loadingMessage = ref("보고서를 불러오는 중입니다...");
const error = ref(null);
const pdfUrl = ref(null);
const saving = ref(false);
const extractedData = ref(null);
const canonicalData = ref(null);
const pdfS3Path = ref(null);
const projectId = route.query.projectId;
const pipelineId = route.query.pipelineId;
const reportId = route.query.reportId;
const loadReport = async () => {
  if (!projectId) {
    error.value = "프로젝트 정보가 없습니다.";
    return;
  }
  loading.value = true;
  error.value = null;
  pdfUrl.value = null;
  try {
    // ✅ 1단계: 프로젝트 정보 가져오기
    loadingMessage.value = "프로젝트 정보를 불러오는 중...";
    console.log("=== 프로젝트 조회 ===");
    console.log("프로젝트 ID:", projectId);
    const projectResponse = await projectAPI.getProject(projectId);
    console.log("프로젝트 응답:", projectResponse);
    if (!projectResponse.success) {
      throw new Error("프로젝트 정보를 가져올 수 없습니다.");
    }
    const project = projectResponse.data;
    const filePath = project.filePath;
    if (!filePath) {
      throw new Error("프로젝트에 파일 경로가 없습니다.");
    }
    console.log("파일 경로 원본:", filePath);
    console.log("파일 경로 타입:", typeof filePath);
    // ✅ 콤마로 구분된 문자열을 배열로 변환
    let filePathArray;
    if (typeof filePath === "string") {
      if (filePath.includes(",")) {
        // "path1,path2,path3" → ["path1", "path2", "path3"]
        filePathArray = filePath
          .split(",")
          .map((path) => path.trim())
          .filter((path) => path);
      } else {
        // "path1" → ["path1"]
        filePathArray = [filePath];
      }
    } else if (Array.isArray(filePath)) {
      filePathArray = filePath;
    } else {
      throw new Error("파일 경로 형식이 올바르지 않습니다.");
    }
    console.log("파싱된 파일 경로 배열:", filePathArray);
    console.log("파일 개수:", filePathArray.length);
    for (let i = 0; i < filePathArray.length; i++) {
      console.log(`  [${i}] ${filePathArray[i]}`);
    }
    // ✅ 2단계: Extract 실행
    loadingMessage.value = "데이터를 추출하는 중... (30초~1분 소요)";
    console.log("=== Extract 실행 ===");
    console.log("전송할 파일 경로:", filePathArray);
    const extractResponse = await fastAPIAPI.extract(filePathArray);
    console.log("Extract 응답:", extractResponse);
    if (!extractResponse.success) {
      throw new Error("데이터 추출 실패");
    }
    extractedData.value = extractResponse.data;
    const perSourceFields = extractResponse.data.perSourceFields;
    const perSourceProvenance = extractResponse.data.perSourceProvenance;
    if (!perSourceFields || !perSourceProvenance) {
      console.error("Extract 결과:", extractResponse.data);
      throw new Error("추출된 데이터 형식이 올바르지 않습니다.");
    }
    console.log("✅ Extract 완료:");
    console.log("- 소스 개수:", Object.keys(perSourceFields).length);
    // ✅ 3단계: Canonical 실행
    loadingMessage.value = "보고서를 생성하는 중... (30초~1분 소요)";
    console.log("=== Canonical 실행 ===");
    const canonicalResponse = await fastAPIAPI.canonical(
      perSourceFields,
      perSourceProvenance
    );
    console.log("Canonical 응답:", canonicalResponse);
    if (!canonicalResponse.success) {
      throw new Error("보고서 생성 실패");
    }
    canonicalData.value = canonicalResponse.data;
    console.log("✅ Canonical 완료:");
    console.log("- canonical:", canonicalData.value.canonical);
    console.log("- pdfReport:", canonicalData.value.pdfReport);
    console.log("- pdfUrl:", canonicalData.value.pdfUrl);
    // ✅ 4단계: PDF URL 설정
    const pdfPath =
      canonicalData.value.pdfReport ||
      canonicalData.value.pdf_report ||
      canonicalData.value.pdfUrl ||
      canonicalData.value.pdf_url;
    if (!pdfPath) {
      console.error("❌ PDF 경로를 찾을 수 없습니다:", canonicalData.value);
      throw new Error("PDF 보고서가 생성되지 않았습니다.");
    }
    console.log("✅ PDF 경로 발견:", pdfPath);
    pdfS3Path.value = pdfPath;
    if (pdfPath.startsWith("s3://")) {
      loadingMessage.value = "PDF URL을 생성하는 중...";
      console.log("S3 경로를 Presigned URL로 변환 중:", pdfPath);
      const presignedResponse = await projectAPI.getPresignedUrl(pdfPath);
      console.log("Presigned URL 응답:", presignedResponse);
      if (!presignedResponse.success || !presignedResponse.data) {
        throw new Error("PDF URL 생성에 실패했습니다.");
      }
      pdfUrl.value = presignedResponse.data.url || presignedResponse.data;
      console.log("✅ Presigned URL 설정 완료:", pdfUrl.value);
    } else {
      pdfUrl.value = pdfPath;
      console.log("✅ HTTP URL 설정 완료:", pdfUrl.value);
    }
  } catch (err) {
    console.error("보고서 로드 실패:", err);
    error.value =
      err.response?.data?.message ||
      err.message ||
      "보고서를 불러오는데 실패했습니다.";
  } finally {
    loading.value = false;
  }
};
const getCategoryFromFieldName = (fieldName) => {
  const lower = fieldName.toLowerCase();
  if (lower.includes("allergen") || lower.includes("알레르기")) {
    return "ALLERGEN";
  }
  if (
    lower.includes("nutrition") ||
    lower.includes("영양") ||
    lower.includes("순도") ||
    lower.includes("퍼센트")
  ) {
    return "NUTRITION";
  }
  if (
    lower.includes("중금속") ||
    lower.includes("납_pb") ||
    lower.includes("카드뮴_cd")
  ) {
    return "HEAVY_METAL";
  }
  if (lower.includes("additive") || lower.includes("첨가물")) {
    return "ADDITIVE";
  }
  if (
    lower.includes("expiry") ||
    lower.includes("유통기한") ||
    lower.includes("date")
  ) {
    return "DATE";
  }
  if (lower.includes("origin") || lower.includes("원산지")) {
    return "ORIGIN";
  }
  if (lower.includes("product") || lower.includes("제품")) {
    return "PRODUCT";
  }
  return "GENERAL";
};
const handleApprove = async () => {
  if (!canonicalData.value) {
    error.value = "저장할 데이터가 없습니다.";
    return;
  }
  if (!pdfS3Path.value) {
    error.value = "PDF 경로가 없습니다.";
    return;
  }
  saving.value = true;
  try {
    console.log("=== 기존 데이터 삭제 시작 ===");
    try {
      await labelDataAPI.deleteProjectLabelData(projectId);
      console.log("✅ 기존 데이터 삭제 완료");
    } catch (err) {
      console.warn("⚠️ 기존 데이터 삭제 실패:", err);
    }
    console.log("=== 데이터 저장 시작 ===");
    const canonical = canonicalData.value.canonical;
    if (!canonical || !canonical.fields) {
      throw new Error("Canonical 데이터가 없습니다.");
    }
    const fields = canonical.fields;
    const provenance = canonical.provenance || {};
    const fieldTags =
      canonicalData.value.fieldTags || canonicalData.value.field_tags || {};
    console.log("✅ 저장할 데이터:");
    console.log("- fields 개수:", Object.keys(fields).length);
    const labelDataList = [];
    const processValue = (fieldPath, value, parentCategory = null) => {
      if (Array.isArray(value)) {
        value.forEach((item, index) => {
          const newFieldPath = `${fieldPath}_${index}`;
          processValue(
            newFieldPath,
            item,
            getCategoryFromFieldName(newFieldPath)
          );
        });
        return;
      }
      if (typeof value === "object" && value !== null) {
        Object.entries(value).forEach(([subKey, subValue]) => {
          const newFieldPath = `${fieldPath}_${subKey}`;
          processValue(
            newFieldPath,
            subValue,
            getCategoryFromFieldName(newFieldPath)
          );
        });
        return;
      }
      const stringValue =
        value === null || value === undefined ? "" : String(value);
      const category = getCategoryFromFieldName(fieldPath);
      const provenanceList = provenance[fieldPath] || [];
      const tagsList = fieldTags[fieldPath] || [];
      labelDataList.push({
        fieldName: fieldPath,
        originalValue: stringValue,
        translatedValue: stringValue,
        category:
          category !== "GENERAL" ? category : parentCategory || "GENERAL",
        provenance:
          provenanceList.length > 0 ? JSON.stringify(provenanceList) : null,
        tags: tagsList.length > 0 ? tagsList.join(",") : null,
      });
    };
    Object.entries(fields).forEach(([key, value]) => {
      processValue(key, value);
    });
    console.log(`✅ 총 ${labelDataList.length}개 레코드 생성`);
    if (labelDataList.length === 0) {
      throw new Error("저장할 데이터가 없습니다.");
    }
    const saveResponse = await labelDataAPI.saveLabelDataBatch(
      projectId,
      labelDataList
    );
    if (!saveResponse.success) {
      throw new Error(saveResponse.error || "데이터 저장 실패");
    }
    console.log("✅ LabelData 저장 완료");
    // ✅ 프로젝트에 PDF 경로 저장
    console.log("=== 프로젝트에 PDF 경로 저장 ===");
    console.log("프로젝트 ID:", projectId);
    console.log("PDF S3 경로:", pdfS3Path.value);
    try {
      const pdfResponse = await projectAPI.updatePdfPath(
        projectId,
        pdfS3Path.value
      );
      console.log("PDF 경로 저장 응답:", pdfResponse);
      console.log("✅ 프로젝트 PDF 경로 저장 완료");
    } catch (err) {
      console.error("❌ PDF 경로 저장 실패:", err);
      console.error("에러 상세:", err.response?.data);
      throw new Error(
        "PDF 경로 저장 실패: " + (err.response?.data?.message || err.message)
      );
    }
    sessionStorage.setItem("currentProjectId", projectId);
    if (pipelineId) sessionStorage.setItem("currentPipelineId", pipelineId);
    if (reportId) sessionStorage.setItem("currentReportId", reportId);
    goResults();
  } catch (err) {
    console.error("데이터 저장 실패:", err);
    error.value =
      err.response?.data?.message ||
      err.message ||
      "데이터를 저장하는데 실패했습니다.";
  } finally {
    saving.value = false;
  }
};
const goUpload = () => router.push("/");
const goResults = () => {
  router.push({
    path: "/results",
    query: { projectId, pipelineId, reportId },
  });
};
onMounted(() => {
  loadReport();
});
onBeforeUnmount(() => {
  if (pdfUrl.value && pdfUrl.value.startsWith("blob:")) {
    window.URL.revokeObjectURL(pdfUrl.value);
  }
});
</script>
