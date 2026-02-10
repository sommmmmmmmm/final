<template>
  <section class="panel">
    <div v-if="loading" class="panel-loading">
      <div class="spinner"></div>
      <p>원본 데이터 로딩 중...</p>
    </div>
    <template v-else>
      <h2 class="panel-title">원본 데이터</h2>
      <div class="info-list">
        <div
          v-for="item in filteredItems"
          :key="item.id"
          class="info-card"
          :class="isActive(item) && 'card-active'"
          @click="onSelect(item)"
          @mouseenter="onEnter(item)"
          @mouseleave="onLeave"
        >
          <div class="info-text">
            <span class="info-label">{{ item.label }}</span>
            <span class="info-value">{{ item.value }}</span>
          </div>
          <span class="chip" :class="item.tone">{{ item.tag }}</span>
        </div>
      </div>
    </template>
  </section>
</template>
<script setup>
import { computed } from "vue";
const props = defineProps({
  canonicalData: { type: Object, default: null },
  hoveredLink: Object,
  selectedTag: String,
  hoverTag: String,
  selectedLink: Object,
  loading: { type: Boolean, default: false },
});
const emit = defineEmits(["hover-link", "leave-link", "select-link"]);
const onEnter = (item) => emit("hover-link", { linkId: item.linkId });
const onLeave = () => emit("leave-link");
const onSelect = (item) => emit("select-link", { linkId: item.linkId });
// ✅ 영문 field_id → 한글 필드명 매핑 테이블
const fieldIdMapping = {
  product_basic_info: "제품기본정보",
  product_coa_basic_info: "제품coa기본정보",
  product_specification_basic_info: "제품규격서기본정보",
  formulation_table: "배합표",
  ingredient_specification_list: "원료규격서목록",
  general_analysis: "일반분석",
  microbiology: "미생물",
  nutritional_analysis_results: "영양성분분석결과",
  specification_mandatory_items: "규격서의무항목",
  specification_optional_items: "규격서선택항목",
};
const normalizeFieldPath = (fieldPath) => {
  if (!fieldPath) return "";
  return fieldPath
    .replace(/\[(\d+)\]/g, "-$1")
    .replace(/\./g, "-")
    .replace(/_/g, "-")
    .toLowerCase();
};
const isActive = (item) => {
  if (props.hoverTag && item.tag === props.hoverTag) return true;
  if (props.selectedTag && item.tag === props.selectedTag) return true;
  if (props.hoveredLink && props.hoveredLink.linkId === item.linkId)
    return true;
  if (props.selectedLink && props.selectedLink.linkId === item.linkId)
    return true;
  if (
    props.hoveredLink?.affectedTags &&
    props.hoveredLink.affectedTags.length > 0
  ) {
    const normalizedItemId = normalizeFieldPath(
      item.linkId.replace("canonical-", "")
    );
    const isMatch = props.hoveredLink.affectedTags.some((tag) => {
      const koreanField = fieldIdMapping[tag];
      if (koreanField) {
        const normalizedKorean = normalizeFieldPath(koreanField);
        if (
          normalizedItemId.includes(normalizedKorean) ||
          normalizedKorean.includes(normalizedItemId)
        ) {
          return true;
        }
      }
      return false;
    });
    return isMatch;
  }
  return false;
};
const getCategoryInfo = (fieldName) => {
  const name = fieldName.toLowerCase();
  if (name.includes("알레르겐")) {
    return { tag: "알레르겐", tone: "chip-warn" };
  }
  if (name.includes("영양") || name.includes("원료") || name.includes("배합")) {
    return { tag: "영양 · 단위", tone: "chip-nutrition" };
  }
  if (name.includes("첨가물")) {
    return { tag: "첨가물 · 코드", tone: "chip-amber" };
  }
  if (name.includes("기한") || name.includes("유통")) {
    return { tag: "표기 · 기한", tone: "chip-shelflife" };
  }
  if (name.includes("원산지") || name.includes("제조")) {
    return { tag: "원산지 · 공장", tone: "chip-origin" };
  }
  return { tag: "일반 정보", tone: "chip-neutral" };
};
const formatValue = (value) => {
  if (value === null || value === undefined) return "(비어있음)";
  if (typeof value === "string") return value;
  if (typeof value === "number") return String(value);
  if (typeof value === "boolean") return value ? "Yes" : "No";
  if (Array.isArray(value)) return null; // 배열은 flattenArray에서 처리
  if (typeof value === "object") return null; // 객체는 별도 처리
  return JSON.stringify(value);
};
const flattenArray = (arr, parentKey, categoryInfo) => {
  const result = [];
  if (!Array.isArray(arr) || arr.length === 0) return result;
  arr.forEach((item, idx) => {
    if (typeof item === "object" && item !== null && !Array.isArray(item)) {
      for (const [key, value] of Object.entries(item)) {
        result.push({
          label: `${parentKey}[${idx + 1}] - ${key}:`,
          value: String(value),
          tag: categoryInfo.tag,
          tone: categoryInfo.tone,
          linkId: `canonical-${parentKey}-${idx}-${key}`,
        });
      }
    } else {
      result.push({
        label: `${parentKey}[${idx + 1}]:`,
        value: String(item),
        tag: categoryInfo.tag,
        tone: categoryInfo.tone,
        linkId: `canonical-${parentKey}-${idx}`,
      });
    }
  });
  return result;
};
const items = computed(() => {
  if (!props.canonicalData || !props.canonicalData.fields) {
    return [];
  }
  const fields = props.canonicalData.fields;
  const result = [];
  let index = 0;
  for (const [fieldKey, fieldValue] of Object.entries(fields)) {
    // ✅ 한글 키만 표시 (영문 키는 건너뛰기)
    if (!/[ㄱ-ㅎ|ㅏ-ㅣ|가-힣]/.test(fieldKey)) {
      continue;
    }
    const categoryInfo = getCategoryInfo(fieldKey);
    if (Array.isArray(fieldValue)) {
      const flattened = flattenArray(fieldValue, fieldKey, categoryInfo);
      flattened.forEach((item) =>
        result.push({ id: `canonical-${index++}`, ...item })
      );
      continue;
    }
    if (fieldValue && typeof fieldValue === "object") {
      for (const [subKey, subValue] of Object.entries(fieldValue)) {
        if (Array.isArray(subValue)) {
          const flattened = flattenArray(
            subValue,
            `${fieldKey}-${subKey}`,
            categoryInfo
          );
          flattened.forEach((item) =>
            result.push({ id: `canonical-${index++}`, ...item })
          );
        } else {
          const formattedValue = formatValue(subValue);
          if (formattedValue !== null) {
            result.push({
              id: `canonical-${index++}`,
              label: `${fieldKey} - ${subKey}:`,
              value: formattedValue,
              tag: categoryInfo.tag,
              tone: categoryInfo.tone,
              linkId: `canonical-${fieldKey}-${subKey}`,
            });
          }
        }
      }
    } else {
      const formattedValue = formatValue(fieldValue);
      if (formattedValue !== null) {
        result.push({
          id: `canonical-${index++}`,
          label: `${fieldKey}:`,
          value: formattedValue,
          tag: categoryInfo.tag,
          tone: categoryInfo.tone,
          linkId: `canonical-${fieldKey}`,
        });
      }
    }
  }
  console.log(`✅ LeftPanel 원본 데이터 (한글만): ${result.length}개`);
  return result;
});
const filteredItems = computed(() =>
  props.selectedTag
    ? items.value.filter((item) => item.tag === props.selectedTag)
    : items.value
);
</script>
