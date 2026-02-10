<template>
  <Teleport to="body">
    <div
      v-if="show"
      class="modal-backdrop dialog-modal"
      @click.self="onClose"
    >
      <div class="modal dialog-modal-content">
        <header class="modal-head">
          <div class="modal-title">{{ title || "알림" }}</div>
          <button class="modal-close" @click="onClose">×</button>
        </header>
        <div class="modal-message-body">
          {{ message }}
        </div>
        <div class="modal-actions">
          <button class="primary-btn" @click="onClose">확인</button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
<script setup>
const props = defineProps({
  show: { type: Boolean, default: false },
  title: { type: String, default: "알림" },
  message: { type: String, default: "" },
});
const emit = defineEmits(["close"]);
const onClose = () => {
  emit("close");
};
</script>
