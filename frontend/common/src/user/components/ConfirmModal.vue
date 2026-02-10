<template>
  <Teleport to="body">
    <div
      v-if="show"
      class="modal-backdrop dialog-modal"
      @click.self="$emit('close')"
    >
      <div class="modal dialog-modal">
        <header class="modal-head">
          <div class="modal-title">{{ title || "확인" }}</div>
          <button class="modal-close" @click="$emit('close')">×</button>
        </header>
        <div class="modal-message-body">
          {{ message }}
        </div>
        <div class="modal-actions">
          <button class="ghost-btn" @click="$emit('close')">
            {{ cancelText }}
          </button>
          <button class="primary-btn" @click="$emit('confirm')">
            {{ confirmText }}
          </button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
<script setup>
defineProps({
  show: { type: Boolean, default: false },
  title: { type: String, default: "확인" },
  message: { type: String, default: "" },
  confirmText: { type: String, default: "확인" },
  cancelText: { type: String, default: "취소" },
});
defineEmits(["confirm", "close"]);
</script>
