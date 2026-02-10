import axios from "axios";
// const API_BASE_URL =
// import.meta.env.VITE_API_BASE_URL || "https://labelable-user.skala25a.project.skala-ai.com/api";

const API_BASE_URL = 'http://localhost:8080/api'

const api = axios.create({
  baseURL: API_BASE_URL,
  headers: {
    "Content-Type": "application/json",
  },
});
// 요청 인터셉터 - JWT 토큰 자동 추가
api.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem("token");
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => Promise.reject(error)
);
// 응답 인터셉터 - 에러 처리
api.interceptors.response.use(
  (response) => response.data,
  (error) => {
    if (error.response?.status === 401) {
      localStorage.removeItem("token");
      window.location.href = "/login";
    }
    return Promise.reject(error);
  }
);
/**
 * ============================================
 * AuthController 매핑
 * ============================================
 */
export const authAPI = {
  login: (email, password) => api.post("/auth/login", { email, password }),
  register: (username, email, password) =>
    api.post("/auth/register", { username, email, password }),
  checkUsername: (username) =>
    api.get("/auth/check-username", { params: { username } }),
  checkEmail: (email) => api.get("/auth/check-email", { params: { email } }),
};
/**
 * ============================================
 * UserController 매핑
 * ============================================
 */
export const userAPI = {
  getCurrentUser: () => api.get("/users/me"),
};
/**
 * ============================================
 * ReviewController (기존 ProjectController)
 * ============================================
 */
export const projectAPI = {
  // ✅ 다중 파일 업로드로 변경
  uploadFile: (title, country, files) => {
    const formData = new FormData();
    formData.append("title", title);
    formData.append("country", country);
    // ✅ files가 배열인 경우 모두 추가
    if (Array.isArray(files)) {
      files.forEach((file) => {
        formData.append("files", file);
      });
    } else if (files) {
      // 단일 파일인 경우
      formData.append("files", files);
    }
    return api.post("/review/upload", formData, {
      headers: { "Content-Type": "multipart/form-data" },
    });
  },
  getProjects: () => api.get("/review"),
  getProject: (id) => api.get(`/review/${id}`),
  deleteProject: (id) => api.delete(`/review/${id}`),
  getPresignedUrl: (s3Path) => api.post(`/s3/presigned-url`, { s3Path }),
  updatePdfPath: (projectId, pdfPath) =>
    api.patch(`/review/${projectId}/pdf-path`, { pdfPath }),
};
/**
 * ============================================
 * LabelDataController 매핑
 * ============================================
 */
export const labelDataAPI = {
  getProjectLabelData: (projectId) =>
    api.get(`/label-data/project/${projectId}`),
  getLabelData: (id) => api.get(`/label-data/${id}`),
  getSourceData: (projectId) =>
    api.get(`/label-data/project/${projectId}/source-data`),
  saveLabelDataBatch: (projectId, labelDataList) =>
    api.post(`/label-data/project/${projectId}/batch`, labelDataList),
  deleteProjectLabelData: (projectId) =>
    api.delete(`/label-data/project/${projectId}`),
};
/**
 * ============================================
 * PipelineController 매핑
 * ============================================
 */
export const pipelineAPI = {
  executePipeline: (projectId, pipelineType = "ANALYSIS", config = {}) =>
    api.post("/pipelines/execute", { projectId, pipelineType, config }),
  getPipelineStatus: (id) => api.get(`/pipelines/${id}/status`),
  getPipelineResult: (id) => api.get(`/pipelines/${id}/result`),
  stopPipeline: (id) => api.post(`/pipelines/${id}/stop`),
  getResult: (id) => api.get(`/pipelines/${id}/result`),
};
/**
 * ============================================
 * ReportController 매핑
 * ============================================
 */
export const reportAPI = {
  createReport: (projectId, reportType = "FINAL", options = {}) =>
    api.post("/reports", { projectId, reportType, ...options }),
  getReportStatus: (id) => api.get(`/reports/${id}/status`),
  getReport: (id) => api.get(`/reports/${id}`),
  getReports: (reportType = null) =>
    api.get("/reports", { params: reportType ? { reportType } : {} }),
  previewPDF: async (id) => {
    const response = await axios.get(`${API_BASE_URL}/reports/${id}/preview`, {
      headers: {
        Authorization: `Bearer ${localStorage.getItem("token")}`,
      },
      responseType: "blob",
    });
    return response.data;
  },
  acceptReport: (id) => api.post(`/reports/${id}/accept`),
  rejectReport: (id) => api.post(`/reports/${id}/reject`),
  downloadReport: async (id, format = "PDF") => {
    const response = await axios.get(`${API_BASE_URL}/reports/${id}/download`, {
      params: { format },
      headers: {
        Authorization: `Bearer ${localStorage.getItem("token")}`,
      },
      responseType: "blob",
    });
    return response.data;
  },
  deleteReport: (id) => api.delete(`/reports/${id}`),
};
/**
 * ============================================
 * CanonicalController 매핑
 * ============================================
 */
export const canonicalAPI = {
  integrateReports: (reportIds) => api.post("/canonical/integrate", reportIds),
  integrateProjectReports: (projectId) =>
    api.post(`/canonical/integrate/project/${projectId}`),
};
/**
 * ============================================
 * LabelJob Report (FastAPI) - 최종 보고서/PDF
 * ============================================
 */
export const labelJobReportAPI = {
  generateReport: (jobId) => api.post(`/label-jobs/${jobId}/report`),
  downloadPdf: async (jobId) => {
    const response = await api.get(`/label-jobs/${jobId}/report/pdf`, {
      responseType: "blob",
    });
    return response;
  },
  getJob: (jobId) => api.get(`/label-jobs/${jobId}`),
};
/**
 * ============================================
 * FastAPI 직접 호출 (백엔드 프록시 통해서)
 * ============================================
 */
// FastAPI 직접 호출 (백엔드 프록시 통해서)
export const fastAPIAPI = {
  extract: async (filePaths) => {
    console.log("=== FastAPI Extract 호출 ===");
    console.log("파일 경로:", filePaths);
    try {
      // ✅ 배열을 { filePaths: [...] } 형식으로 감싸서 전송
      const response = await api.post("/fastapi/extract", {
        filePaths: filePaths,
      });
      console.log("Extract 응답:", response);
      if (response.success && response.data) {
        const perSourceFields =
          response.data.perSourceFields || response.data.per_source_fields;
        const perSourceProvenance =
          response.data.perSourceProvenance ||
          response.data.per_source_provenance ||
          response.data.fieldSourceProvenance ||
          response.data.field_source_provenance;
        console.log("✅ Extract 데이터 파싱:");
        console.log("- perSourceFields:", perSourceFields ? "있음" : "없음");
        console.log(
          "- perSourceProvenance:",
          perSourceProvenance ? "있음" : "없음"
        );
        return {
          success: true,
          data: {
            perSourceFields: perSourceFields,
            perSourceProvenance: perSourceProvenance,
            stats: response.data.stats,
            errors: response.data.errors,
          },
        };
      }
      throw new Error("Extract 응답 형식 오류");
    } catch (err) {
      console.error("Extract 호출 실패:", err);
      throw err;
    }
  },
  canonical: async (perSourceFields, perSourceProvenance) => {
    console.log("=== FastAPI Canonical 호출 ===");
    console.log("perSourceFields:", perSourceFields);
    console.log("perSourceProvenance:", perSourceProvenance);
    try {
      const response = await api.post("/fastapi/canonical", {
        perSourceFields,
        perSourceProvenance,
      });
      console.log("Canonical 응답:", response);
      if (response.success && response.data) {
        return {
          success: true,
          data: {
            mapping: response.data.mapping,
            consistency: response.data.consistency,
            canonical: response.data.canonical,
            fieldTags: response.data.fieldTags || response.data.field_tags,
            pdfReport: response.data.pdfReport || response.data.pdf_report,
            pdfUrl: response.data.pdfUrl || response.data.pdf_url,
            pdfError: response.data.pdfError || response.data.pdf_error,
          },
        };
      }
      throw new Error("Canonical 응답 형식 오류");
    } catch (err) {
      console.error("Canonical 호출 실패:", err);
      throw err;
    }
  },
};
/**
 * ============================================
 * TranslationController 매핑 (번역 & 규제 진단)
 * ============================================
 */
export const translationAPI = {
  // 번역 & 진단 시작
  startTranslation: (projectId, targetCountry) =>
    api.post(`/translation/projects/${projectId}/start`, null, {
      params: { targetCountry },
    }),
  // 원본 Canonical 데이터 조회 (왼쪽 패널)
  getCanonical: (projectId) =>
    api.get(`/translation/projects/${projectId}/canonical`),
  // 번역 결과 조회 (가운데 패널)
  getTranslation: (projectId) =>
    api.get(`/translation/projects/${projectId}/translation`),
  // 진단 결과 조회 (오른쪽 패널)
  getDiagnosis: (projectId) =>
    api.get(`/translation/projects/${projectId}/diagnosis`),
  // 번역 & 진단 상태 조회
  getStatus: (projectId) =>
    api.get(`/translation/projects/${projectId}/status`),
};
export default api;
