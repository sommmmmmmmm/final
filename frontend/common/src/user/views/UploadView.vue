<script setup>
import { ref } from "vue";
import { useRouter } from "vue-router";
import { projectAPI, pipelineAPI, reportAPI } from "../services/api";
const router = useRouter();
const title = ref("");
const country = ref("");
const dragOver = ref(false);
const files = ref([]);
const loading = ref(false);
const errorMessage = ref("");
const statusMessage = ref("");
const formatSize = (bytes) => {
  if (bytes === 0 || isNaN(bytes)) return "0KB";
  const kb = bytes / 1024;
  return `${kb.toFixed(2)}KB`;
};
const addFiles = (fileList) => {
  const incoming = Array.from(fileList).map((f) => ({
    name: f.name,
    size: formatSize(f.size),
    file: f,
    status: "대기",
  }));
  files.value = [...files.value, ...incoming];
};
const onFileSelect = (e) => {
  addFiles(e.target.files || []);
  e.target.value = "";
};
const onDrop = (e) => {
  dragOver.value = false;
  addFiles(e.dataTransfer.files || []);
};
const onDragOver = () => {
  dragOver.value = true;
};
const onDragLeave = () => {
  dragOver.value = false;
};
const removeFile = (name) => {
  files.value = files.value.filter((f) => f.name !== name);
};
const waitForPipeline = (pipelineId) => {
  return new Promise((resolve, reject) => {
    const checkStatus = async () => {
      try {
        const response = await pipelineAPI.getPipelineStatus(pipelineId);
        console.log("파이프라인 상태:", response);
        if (response.success) {
          const status = response.data.status;
          const steps = response.data.steps || [];
          const activeStep =
            steps.find((step) => step.status === "IN_PROGRESS") ||
            steps.find((step) => step.status === "PENDING");
          if (activeStep?.stepName) {
            statusMessage.value = `파이프라인 진행 중: ${activeStep.stepName}`;
          }
          if (status === "COMPLETED") {
            statusMessage.value = "파이프라인 완료";
            resolve(response.data);
          } else if (status === "FAILED") {
            const errorDetails =
              response.data.steps
                ?.filter((step) => step.status === "FAILED")
                .map((step) => `${step.stepName}: ${step.message}`)
                .join(", ") || "알 수 없는 오류";
            reject(new Error(`파이프라인 실행 실패 - ${errorDetails}`));
          } else {
            setTimeout(checkStatus, 3000);
          }
        } else {
          setTimeout(checkStatus, 3000);
        }
      } catch (err) {
        console.error("파이프라인 상태 확인 중 에러:", err);
        reject(err);
      }
    };
    checkStatus();
  });
};
const waitForReport = (reportId) => {
  return new Promise((resolve, reject) => {
    const checkStatus = async () => {
      try {
        const response = await reportAPI.getReportStatus(reportId);
        console.log("보고서 상태:", response);
        if (response.success) {
          const status = response.data.status;
          if (status === "COMPLETED") {
            resolve(response.data);
          } else if (status === "FAILED") {
            reject(
              new Error(
                `보고서 생성 실패: ${
                  response.data.message || "알 수 없는 오류"
                }`
              )
            );
          } else {
            setTimeout(checkStatus, 3000);
          }
        } else {
          setTimeout(checkStatus, 3000);
        }
      } catch (err) {
        console.error("보고서 상태 확인 중 에러:", err);
        reject(err);
      }
    };
    checkStatus();
  });
};
const handleUpload = async () => {
  errorMessage.value = "";
  statusMessage.value = "";
  // 유효성 검사
  if (!title.value.trim()) {
    errorMessage.value = "제목을 입력하세요.";
    return;
  }
  if (!country.value) {
    errorMessage.value = "수출국을 선택하세요.";
    return;
  }
  if (files.value.length === 0) {
    errorMessage.value = "파일을 첨부하세요.";
    return;
  }
  loading.value = true;
  try {
    // 1. 프로젝트 생성
    statusMessage.value = "프로젝트 생성 중...";
    console.log("=== 프로젝트 생성 요청 ===");
    console.log("제목:", title.value);
    console.log("수출국:", country.value);
    console.log("파일 개수:", files.value.length);
    // ✅ 모든 파일의 File 객체를 배열로 전달
    const fileObjects = files.value.map((f) => f.file);
    console.log(
      "전송할 파일들:",
      fileObjects.map((f) => f.name)
    );
    const projectResponse = await projectAPI.uploadFile(
      title.value,
      country.value,
      fileObjects // ✅ 배열로 전달
    );
    console.log("프로젝트 생성 응답:", projectResponse);
    if (!projectResponse.success) {
      throw new Error(projectResponse.message || "프로젝트 생성 실패");
    }
    const projectId = projectResponse.data.id;
    console.log("✅ 프로젝트 ID:", projectId);
    // 2. 파이프라인 실행
    statusMessage.value = "파이프라인 실행 중...";
    console.log("=== 파이프라인 실행 요청 ===");
    const pipelineResponse = await pipelineAPI.executePipeline(
      projectId,
      "ANALYSIS"
    );
    console.log("파이프라인 실행 응답:", pipelineResponse);
    if (!pipelineResponse.success) {
      throw new Error(pipelineResponse.message || "파이프라인 실행 실패");
    }
    const pipelineId = pipelineResponse.data.id;
    console.log("✅ 파이프라인 ID:", pipelineId);
    // 3. 파이프라인 완료 대기
    statusMessage.value = "데이터 분석 중... (최대 1분 소요)";
    console.log("=== 파이프라인 완료 대기 ===");
    await waitForPipeline(pipelineId);
    console.log("✅ 파이프라인 완료");
    // 3-1. 파이프라인 결과(규제 필드 체크리스트) 저장
    sessionStorage.setItem("analysisPipelineId", pipelineId);
    try {
      const pipelineResult = await pipelineAPI.getPipelineResult(pipelineId);
      const resultData = pipelineResult?.data || {};
      const checklist =
        resultData.checklistResult || resultData.checklist_result;
      if (checklist) {
        sessionStorage.setItem(
          "analysisChecklistResult",
          JSON.stringify(checklist)
        );
      } else {
        sessionStorage.removeItem("analysisChecklistResult");
      }
    } catch (err) {
      console.warn("파이프라인 결과 조회 실패:", err);
    }
    // 4. 보고서 생성
    statusMessage.value = "보고서 생성 중...";
    console.log("=== 보고서 생성 요청 ===");
    const reportResponse = await reportAPI.createReport(projectId, "FINAL", {
      pipelineId: pipelineId,
    });
    console.log("보고서 생성 응답:", reportResponse);
    if (!reportResponse.success) {
      throw new Error(reportResponse.message || "보고서 생성 실패");
    }
    const reportId = reportResponse.data.id;
    console.log("✅ 보고서 ID:", reportId);
    // 5. 보고서 완료 대기
    statusMessage.value = "보고서 완료 대기 중...";
    console.log("=== 보고서 완료 대기 ===");
    await waitForReport(reportId);
    console.log("✅ 보고서 완료");
    // 6. Review 페이지로 이동
    console.log("=== Review 페이지 이동 ===");
    // 라우터 가드가 세션 스토리지의 ID를 확인하므로, 이동 전에 저장
    sessionStorage.setItem("currentProjectId", projectId);
    sessionStorage.setItem("currentPipelineId", pipelineId);
    sessionStorage.setItem("currentReportId", reportId);
    router.push({
      path: "/review",
      query: { projectId, pipelineId, reportId },
    });
  } catch (error) {
    sessionStorage.removeItem("analysisPipelineId");
    sessionStorage.removeItem("analysisChecklistResult");
    console.error("=== 업로드 에러 ===");
    console.error("Error 객체:", error);
    console.error("Error message:", error.message);
    console.error("Error response:", error.response);
    console.error("Error response data:", error.response?.data);
    // 상세 에러 메시지 추출
    let detailedError = error.message;
    if (error.response?.data) {
      if (typeof error.response.data === "string") {
        detailedError = error.response.data;
      } else if (error.response.data.message) {
        detailedError = error.response.data.message;
      } else if (error.response.data.error) {
        detailedError = error.response.data.error;
      } else {
        detailedError = JSON.stringify(error.response.data);
      }
    }
    errorMessage.value = `업로드 실패: ${detailedError}`;
  } finally {
    loading.value = false;
    statusMessage.value = "";
  }
};
</script>
<template>
  <div class="upload-wrap">
    <div class="upload-card">
      <h2 class="upload-title">문서 업로드</h2>
      <div class="upload-form">
        <div class="form-row">
          <div class="form-label">제목</div>
          <input
            v-model="title"
            class="form-input"
            type="text"
            placeholder="생성할 보고서 이름을 입력하세요"
          />
        </div>
        <div class="form-row">
          <div class="form-label">수출국</div>
          <div class="select-wrap">
            <select v-model="country" class="form-select">
              <option disabled selected value="">나라를 선택하세요</option>
              <option>미국</option>
              <option>유럽</option>
              <option>일본</option>
              <option>호주</option>
            </select>
          </div>
        </div>
        <div class="form-row form-row-upload">
          <div class="form-label">파일 첨부</div>
          <div class="upload-area">
            <div class="upload-source-row">
              <label class="upload-source" for="fileInput">내 PC</label>
              <input
                id="fileInput"
                type="file"
                class="hidden-file"
                accept=".csv,.xlsx,.xls,.ppt,.pptx,.docx"
                multiple
                @change="onFileSelect"
              />
            </div>
            <div
              class="upload-drop"
              @dragover.prevent="onDragOver"
              @dragleave.prevent="onDragLeave"
              @drop.prevent="onDrop"
              :class="[
                { 'drop-active': dragOver, 'drop-has-files': files.length },
              ]"
            >
              <template v-if="files.length">
                <div class="file-list file-list-inline">
                  <table>
                    <thead>
                      <tr>
                        <th>파일명</th>
                        <th>용량</th>
                        <th>업로드 상태</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr v-for="file in files" :key="file.name">
                        <td class="file-name">
                          <span
                            class="file-remove"
                            @click="removeFile(file.name)"
                            >✕</span
                          >
                          <span>{{ file.name }}</span>
                        </td>
                        <td>{{ file.size }}</td>
                        <td>{{ file.status || "대기" }}</td>
                      </tr>
                    </tbody>
                  </table>
                </div>
              </template>
              <template v-else>
                <div class="drop-inner">
                  <div class="drop-icon">+</div>
                  <div class="drop-text">파일을 마우스로 끌어 오세요</div>
                </div>
              </template>
            </div>
            <div
              v-if="statusMessage"
              style="color: #28346a; font-size: 14px; margin: 10px 0"
            >
              {{ statusMessage }}
            </div>
            <div
              v-if="errorMessage"
              style="
                color: red;
                font-size: 14px;
                margin: 10px 0;
                white-space: pre-wrap;
              "
            >
              {{ errorMessage }}
            </div>
          </div>
        </div>
        
        <div class="form-actions">
          <button class="primary-btn" @click="handleUpload" :disabled="loading">
            {{ loading ? "처리 중..." : "결과 확인하기" }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>
