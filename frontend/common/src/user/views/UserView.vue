<template>
  <div class="report-page">
    <aside class="report-side">
      <div class="report-side-title">보고서</div>
    </aside>
    <section class="report-main">
      <div class="report-filters">
        <div class="report-filter">
          <label for="titleInput">제목</label>
          <input
            id="titleInput"
            v-model="titleInput"
            type="text"
            placeholder="제목을 입력하세요"
            @keyup.enter="applyFilters"
          />
        </div>
        <div class="report-filter">
          <label for="dateInput">생성일자</label>
          <input
            id="dateInput"
            v-model="dateInput"
            type="date"
            @keyup.enter="applyFilters"
          />
        </div>
        <div class="filter-actions">
          <button class="primary-btn report-search-btn" @click="applyFilters">
            검색
          </button>
          <button class="ghost-btn report-reset-btn" @click="resetFilters">
            초기화
          </button>
          <div class="selection-inline">
            <button class="ghost-btn" @click="toggleSelectMode">
              {{ selectMode ? "선택 취소" : "선택" }}
            </button>
            <button
              v-if="selectMode"
              class="primary-btn bulk-delete-btn"
              :disabled="!selectedIds.length"
              @click="bulkDeleteSelected"
            >
              삭제
            </button>
            <span class="selection-count" v-if="selectMode">
              {{ selectedIds.length }}개 선택됨
            </span>
          </div>
        </div>
      </div>
      <div class="report-table-wrapper">
        <table class="report-table">
          <thead>
            <tr>
              <th style="width: 56px">
                <span v-if="selectMode">선택</span>
                <span v-else>X</span>
              </th>
              <th>제목</th>
              <th>정합된 보고서</th>
              <th style="width: 90px">용량</th>
              <th>최종 보고서</th>
              <th style="width: 90px">용량</th>
              <th style="width: 110px">생성 일자</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in filteredRows" :key="row.id">
              <td v-if="selectMode" class="cell-center">
                <input
                  type="checkbox"
                  class="select-checkbox"
                  :value="row.id"
                  v-model="selectedIds"
                  @click.stop
                />
              </td>
              <td
                v-else
                class="cell-center delete-cell"
                @click="removeRow(row.id)"
              >
                X
              </td>
              <td>{{ row.title }}</td>
              <td>
                <span
                  v-if="row.mergeReportUrl"
                  class="report-link"
                  @click="
                    openPdf(row.id, row.mergeReportUrl, `${row.title} 정합본`)
                  "
                >
                  {{ row.mergeReport }}
                </span>
                <span v-else style="color: #999">보고서 없음</span>
              </td>
              <td class="cell-center">{{ row.mergeSize || "-" }}</td>
              <td>
                <span
                  v-if="row.finalReportUrl"
                  class="report-link"
                  @click="
                    openPdf(row.id, row.finalReportUrl, `${row.title} 최종본`)
                  "
                >
                  {{ row.finalReport }}
                </span>
                <span v-else style="color: #999">보고서 없음</span>
              </td>
              <td class="cell-center">{{ row.finalSize || "-" }}</td>
              <td class="cell-center">{{ row.date }}</td>
            </tr>
            <tr v-if="!filteredRows.length">
              <td colspan="7" class="cell-center empty-cell">
                검색 결과가 없습니다.
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <MessageModal
        :show="messageModalVisible"
        :title="messageModalTitle"
        :message="messageModalText"
        @close="closeMessage"
      />
      <ConfirmModal
        :show="confirmVisible"
        :title="confirmTitle"
        :message="confirmMessage"
        :confirm-text="confirmButtonText"
        cancel-text="취소"
        @confirm="handleConfirm"
        @close="closeConfirm"
      />
      <Teleport to="body">
        <div v-if="showModal" class="modal-backdrop" @click.self="closeModal">
          <div class="modal">
            <header class="modal-head">
              <div class="modal-title">{{ modalTitle }}</div>
              <button class="modal-close" @click="closeModal">×</button>
            </header>
            <div v-if="modalLoading" style="padding: 20px; text-align: center">
              PDF를 불러오는 중...
            </div>
            <div v-else-if="modalError" style="padding: 20px; color: red">
              {{ modalError }}
            </div>
            <iframe
              v-else
              class="modal-frame"
              :src="modalSrc"
              title="PDF 미리보기"
            ></iframe>
          </div>
        </div>
      </Teleport>
    </section>
  </div>
</template>
<script setup>
import { computed, ref, onMounted } from "vue";
import { projectAPI } from "../services/api";
import MessageModal from "../components/MessageModal.vue";
import ConfirmModal from "../components/ConfirmModal.vue";
const rows = ref([]);
const showModal = ref(false);
const modalSrc = ref("");
const modalTitle = ref("");
const modalLoading = ref(false);
const modalError = ref("");
const titleInput = ref("");
const dateInput = ref("");
const appliedTitle = ref("");
const appliedDate = ref("");
const selectMode = ref(false);
const selectedIds = ref([]);
const messageModalVisible = ref(false);
const messageModalTitle = ref("알림");
const messageModalText = ref("");
const confirmVisible = ref(false);
const confirmTitle = ref("확인");
const confirmMessage = ref("");
const confirmAction = ref(null);
const confirmButtonText = ref("확인");
onMounted(async () => {
  try {
    console.log("=== 프로젝트 목록 조회 시작 ===");
    const response = await projectAPI.getProjects();
    console.log("프로젝트 목록 응답:", response);
    if (response.success && response.data.projects) {
      rows.value = response.data.projects.map((project) => {
        console.log("프로젝트:", project);
        return {
          id: project.id,
          title: project.title || "제목 없음",
          mergeReport: `${project.title || "프로젝트"}_정합본.pdf`,
          mergeReportUrl:
            project.mergePdfPath ||
            project.merge_pdf_path ||
            project.pdfPath ||
            project.pdf_path, // ✅ DB에 저장된 S3 경로
          mergeSize: project.mergePdfSize || "-",
          finalReport: `${project.title || "프로젝트"}_최종본.pdf`,
          finalReportUrl: project.finalPdfPath || project.final_pdf_path, // ✅ 최종 보고서 경로
          finalSize: project.finalPdfSize || "-",
          date: new Date(project.createdAt)
            .toISOString()
            .split("T")[0]
            .replace(/-/g, "."),
        };
      });
      console.log("✅ 프로젝트 목록 로딩 완료:", rows.value.length, "개");
    }
  } catch (error) {
    console.error("❌ 프로젝트 목록 조회 실패:", error);
  }
});
const applyFilters = () => {
  appliedTitle.value = titleInput.value.trim();
  appliedDate.value = dateInput.value ? dateInput.value.replace(/-/g, ".") : "";
};
const filteredRows = computed(() =>
  rows.value.filter((row) => {
    const matchTitle = appliedTitle.value
      ? row.title.toLowerCase().includes(appliedTitle.value.toLowerCase())
      : true;
    const matchDate = appliedDate.value ? row.date === appliedDate.value : true;
    return matchTitle && matchDate;
  })
);
const resetFilters = () => {
  titleInput.value = "";
  dateInput.value = "";
  appliedTitle.value = "";
  appliedDate.value = "";
};
const openMessage = (message, title = "알림") => {
  messageModalTitle.value = title;
  messageModalText.value = message;
  messageModalVisible.value = true;
};
const closeMessage = () => {
  messageModalVisible.value = false;
  messageModalText.value = "";
};
const openConfirm = (message, action, buttonText = "확인", title = "확인") => {
  confirmTitle.value = title;
  confirmMessage.value = message;
  confirmButtonText.value = buttonText;
  confirmAction.value = action;
  confirmVisible.value = true;
};
const closeConfirm = () => {
  confirmVisible.value = false;
  confirmMessage.value = "";
  confirmAction.value = null;
  confirmButtonText.value = "확인";
};
const handleConfirm = async () => {
  if (confirmAction.value) {
    await confirmAction.value();
  }
  closeConfirm();
};
const toggleSelectMode = () => {
  selectMode.value = !selectMode.value;
  selectedIds.value = [];
};
const bulkDeleteSelected = async () => {
  if (!selectedIds.value.length) {
    openMessage("삭제할 항목을 선택해주세요.");
    return;
  }
  const idsToDelete = [...selectedIds.value];
  openConfirm(
    `선택한 ${idsToDelete.length}개 프로젝트를 삭제하시겠습니까?`,
    async () => {
      const deletedIds = [];
      const failedIds = [];
      for (const id of idsToDelete) {
        try {
          await projectAPI.deleteProject(id);
          deletedIds.push(id);
        } catch (error) {
          console.error("프로젝트 삭제 실패:", error);
          failedIds.push(id);
        }
      }
      if (deletedIds.length) {
        rows.value = rows.value.filter((row) => !deletedIds.includes(row.id));
      }
      selectedIds.value = [];
      if (failedIds.length) {
        openMessage(
          `일부 항목 삭제에 실패했습니다. (${failedIds.length}/${idsToDelete.length})`
        );
      } else {
        openMessage("선택한 항목이 삭제되었습니다.");
      }
    },
    "삭제"
  );
};
const removeRow = async (id) => {
  openConfirm(
    "정말로 이 프로젝트를 삭제하시겠습니까?",
    async () => {
      try {
        await projectAPI.deleteProject(id);
        rows.value = rows.value.filter((row) => row.id !== id);
        openMessage("삭제되었습니다.");
      } catch (error) {
        console.error("프로젝트 삭제 실패:", error);
        const msg =
          error.response?.data?.message ||
          error.message ||
          "프로젝트 삭제에 실패했습니다.";
        openMessage(msg);
      }
    },
    "삭제"
  );
};
const openPdf = async (projectId, s3Path, title) => {
  if (!s3Path) {
    openMessage("보고서 파일 경로가 없습니다.");
    return;
  }
  console.log("=== PDF 열기 ===");
  console.log("프로젝트 ID:", projectId);
  console.log("S3 경로:", s3Path);
  showModal.value = true;
  modalTitle.value = title;
  modalLoading.value = true;
  modalError.value = "";
  modalSrc.value = "";
  try {
    // ✅ S3 경로를 Presigned URL로 변환
    if (s3Path.startsWith("s3://")) {
      console.log("S3 경로를 Presigned URL로 변환 중...");
      const response = await projectAPI.getPresignedUrl(s3Path);
      console.log("Presigned URL 응답:", response);
      if (!response.success || !response.data) {
        throw new Error("PDF URL 생성에 실패했습니다.");
      }
      const presignedUrl = response.data.url || response.data;
      console.log("✅ Presigned URL:", presignedUrl);
      modalSrc.value = presignedUrl;
    } else {
      // 이미 HTTP URL인 경우
      console.log("✅ HTTP URL 사용:", s3Path);
      modalSrc.value = s3Path;
    }
  } catch (error) {
    console.error("❌ PDF 로드 실패:", error);
    modalError.value =
      error.response?.data?.message ||
      error.message ||
      "PDF를 불러오는데 실패했습니다.";
  } finally {
    modalLoading.value = false;
  }
};
const closeModal = () => {
  showModal.value = false;
  modalSrc.value = "";
  modalTitle.value = "";
  modalLoading.value = false;
  modalError.value = "";
};
</script>
