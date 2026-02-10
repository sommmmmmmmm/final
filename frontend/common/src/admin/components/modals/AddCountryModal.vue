<template>
  <div v-if="show" class="modal-overlay" @click="$emit('close')">
    <div class="modal-content" @click.stop>
      <h3>국가 추가</h3>
      <div class="form-group">
        <label>국가명</label>
        <input 
          v-model="name"
          type="text" 
          placeholder="예: 대한민국"
        />
      </div>
      <div class="form-group">
        <label>국가 코드</label>
        <input 
          v-model="code"
          type="text" 
          placeholder="예: KR"
        />
      </div>
      <div class="form-group">
        <label>상태</label>
        <select v-model="status" style="width:100%;padding:8px 10px;background:#0d1117;border:1px solid #30363d;border-radius:6px;color:#c9d1d9;font-size:13px;">
          <option value="active">active</option>
          <option value="inactive">inactive</option>
        </select>
      </div>

      <div v-if="message.text" :class="['status-message', message.type]" v-html="message.text"></div>
      
      <div class="modal-actions" style="display:flex;justify-content:flex-end;align-items:center;">
        <button class="secondary" @click="handleClose">취소</button>
        <button @click="handleAdd">추가</button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useCountryStore } from '../../stores/countryStore'

const props = defineProps({
  show: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['close', 'added'])

const countryStore = useCountryStore()
const name = ref('')
const code = ref('')
const status = ref('active')
const message = ref({ text: '', type: '' })

async function handleAdd() {
  if (!name.value.trim() || !code.value.trim()) {
    message.value = { text: '국가명과 코드를 입력하세요.', type: 'error' }
    return
  }

  message.value = { text: '<span class="spinner"></span>추가 중...', type: 'info' }
  try {
    await countryStore.createCountry({
      name: name.value,
      code: code.value,
      status: status.value
    })
    message.value = { text: '✓ 국가가 추가되었습니다.', type: 'added' }
    setTimeout(() => {
      emit('added')
      handleClose()
    }, 800)
  } catch (err) {
    message.value = { text: `✗ 추가 실패: ${err.message}`, type: 'error' }
  }
}

function handleClose() {
  name.value = ''
  code.value = ''
  status.value = 'active'
  message.value = { text: '', type: '' }
  emit('close')
}
</script>

<style>
/* Scoped styles removed to use global style.css */
</style>
