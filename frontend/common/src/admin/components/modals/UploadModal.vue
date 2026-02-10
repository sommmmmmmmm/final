<template>
  <div v-if="show" class="modal-overlay" @click="$emit('close')">
    <div class="modal-content" @click.stop>
      <h3>문서 수동 업로드</h3>
      <div 
        class="form-group drop-zone"
        @dragover.prevent="handleDragOver"
        @dragleave.prevent="handleDragLeave"
        @drop.prevent="handleDrop"
        @click="triggerFileInput"
        :class="{ 'is-dragging': isDragging }"
      >
        <label>파일 선택 (PDF, DOCX, TXT)</label>
        <input 
          type="file" 
          ref="fileInput"
          multiple 
          accept=".pdf,.docx,.doc,.txt,.html"
          @change="handleFileSelect"
          style="display: none;"
        />
        <div class="drop-message">
          <div v-if="selectedFiles.length === 0">
            <span style="font-size: 24px; display: block; margin-bottom: 8px;">📂</span>
            <p>클릭하여 파일을 선택하거나<br>여기로 드래그 앤 드롭하세요</p>
          </div>
          <div v-else>
            <p style="color: #58a6ff; font-weight: bold;">{{ selectedFiles.length }}개 파일 선택됨</p>
            <ul style="text-align: left; margin-top: 8px; font-size: 12px; color: #8b949e; list-style: none; padding: 0; max-height: 100px; overflow-y: auto;">
              <li v-for="(file, index) in selectedFiles" :key="index">
                📄 {{ file.name }}
              </li>
            </ul>
          </div>
        </div>
      </div>
      <div class="form-group">
        <label>문서 제목 (선택사항)</label>
        <input 
          v-model="title" 
          type="text"
          placeholder="제목을 입력하세요"
        />
      </div>
      <div v-if="status.message" :class="['status-message', status.type]" v-html="status.message"></div>
      <div class="modal-actions">
        <button class="secondary" @click="handleClose">취소</button>
        <button @click="handleUpload">업로드</button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useDocumentStore } from '../../stores/documentStore'

const props = defineProps({
  show: {
    type: Boolean,
    default: false
  },
  country: {
    type: Object,
    default: null
  }
})

const emit = defineEmits(['close', 'uploaded'])

const documentStore = useDocumentStore()
const fileInput = ref(null)
const title = ref('')
const status = ref({ message: '', type: '' })
const isDragging = ref(false)
const selectedFiles = ref([])

function handleDragOver(e) {
  isDragging.value = true
}

function handleDragLeave(e) {
  isDragging.value = false
}

function handleDrop(e) {
  isDragging.value = false
  const files = e.dataTransfer.files
  if (files.length > 0) {
    handleFiles(files)
  }
}

function handleFileSelect(e) {
  const files = e.target.files
  if (files.length > 0) {
    handleFiles(files)
  }
}

function handleFiles(files) {
  // Validate file types if needed
  selectedFiles.value = Array.from(files)
}

function triggerFileInput() {
  if (fileInput.value) {
    fileInput.value.click()
  }
}

async function handleUpload() {
  const files = selectedFiles.value
  if (!props.country) {
    status.value = { message: '국가를 선택한 후 업로드하세요.', type: 'error' }
    setTimeout(() => { status.value = { message: '', type: '' } }, 3000)
    return
  }
  
  if (!files || files.length === 0) {
    status.value = { message: '파일을 선택해주세요.', type: 'error' }
    setTimeout(() => { status.value = { message: '', type: '' } }, 3000)
    return
  }

  status.value = { message: '<span class="spinner"></span>업로드 중...', type: 'info' }

  try {
    const response = await documentStore.uploadDocumentsForCountry(props.country, files, title.value)
    const uploadedCount = response?.uploaded?.length ?? files.length
    const failedCount = response?.failed?.length ?? 0
    const message = failedCount > 0
      ? `✓ ${uploadedCount}개 업로드 완료 (${failedCount}개 실패)`
      : `✓ ${uploadedCount}개 파일 업로드 완료.`

    status.value = { message, type: failedCount > 0 ? 'info' : 'added' }
    
    setTimeout(() => {
      emit('uploaded')
      handleClose()
    }, 1500)
  } catch (err) {
    status.value = { message: `✗ 업로드 실패: ${err.message}`, type: 'error' }
    setTimeout(() => { status.value = { message: '', type: '' } }, 5000)
  }
}

function handleClose() {
  title.value = ''
  status.value = { message: '', type: '' }
  selectedFiles.value = []
  if (fileInput.value) {
    fileInput.value.value = ''
  }
  emit('close')
}
</script>

<style scoped>
.drop-zone {
  border: 2px dashed #30363d;
  border-radius: 8px;
  padding: 20px;
  text-align: center;
  transition: all 0.2s;
  background: #0d1117;
  cursor: pointer;
}

.drop-zone:hover, .drop-zone.is-dragging {
  border-color: #58a6ff;
  background: #161b22;
}

.drop-message {
  color: #8b949e;
  font-size: 13px;
  pointer-events: none; /* Let clicks pass through to the div/input */
}
</style>
