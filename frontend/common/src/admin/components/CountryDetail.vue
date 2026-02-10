<template>
  <div class="section">
    <div class="section-title">
      <div>
        <span style="color:#f0f6fc;">{{ country.name }} 상세 관리</span>
        <span style="font-size:13px;color:#8b949e;margin-left:12px;">
          전체 
          <span style="color:#58a6ff;font-weight:bold;">{{ documentStore.state.allDocuments.length }}</span>
           · 업로드 <span style="color:#ff7b72;font-weight:bold;">{{ uploadedCount }}</span>
           · KB 검색 가능
        </span>
      </div>
    </div>
    
    <div class="tabs" style="display:flex;justify-content:space-between;align-items:center;">
      <div style="display:flex;gap:8px;">
        <button 
          class="tab" 
          :class="{ active: activeTab === 'documents' }"
          @click="activeTab = 'documents'"
        >
          문서 리스트
        </button>
        <button 
          class="tab" 
          :class="{ active: activeTab === 'kb' }"
          @click="activeTab = 'kb'"
        >
          Knowledge Base
        </button>
      </div>
      <div style="display:flex;gap:8px;align-items:center;">
        <button 
          @click="handleCrawl" 
          :disabled="documentStore.state.isSearching"
          style="padding:8px 16px;background:#0891b2;border:1px solid #06b6d4;border-radius:6px;color:#fff;font-size:13px;font-weight:500;cursor:pointer;white-space:nowrap;"
        >
          <span v-if="!documentStore.state.isSearching">문서 탐색 시작</span>
          <span v-else><span class="spinner"></span>탐색 중...</span>
        </button>
        <div style="color:#8b949e;font-size:12px;">
        </div>
      </div>
    </div>

    <!-- 탭 콘텐츠 영역 -->
    <div style="flex:1;overflow:hidden;margin-top:12px;display:flex;flex-direction:column;height:calc(100% - 100px);">
      <!-- 문서 리스트 탭 -->
      <DocumentList 
        v-show="activeTab === 'documents'"
        :country="country"
        @showUploadModal="$emit('showUploadModal')"
      />

      <!-- KB 관리 탭 -->
      <KnowledgeBase 
        v-show="activeTab === 'kb'"
        :country="country"
      />
    </div>
  </div>
</template>

<script setup>
import { ref, watch, computed } from 'vue'
import DocumentList from './DocumentList.vue'
import KnowledgeBase from './KnowledgeBase.vue'
import { useDocumentStore } from '../stores/documentStore'
import { useKBStore } from '../stores/kbStore'

const props = defineProps({
  country: {
    type: Object,
    required: true
  }
})

const emit = defineEmits(['showUploadModal'])

const activeTab = ref('documents')
const documentStore = useDocumentStore()
const kbStore = useKBStore()

const uploadedCount = computed(() => {
  return documentStore.state.allDocuments.filter(d => d.isUploaded).length
})

watch(() => props.country, (newCountry) => {
  if (newCountry) {
    documentStore.clearDocuments()
    kbStore.resetKB()
    documentStore.loadAllDocuments(newCountry.id)
    activeTab.value = 'documents'
  }
}, { immediate: true })

function handleCrawl() {
  activeTab.value = 'documents'
  documentStore.crawlDocuments(props.country.id)
}
</script>

<style>
/* Scoped styles removed to use global style.css */
</style>
