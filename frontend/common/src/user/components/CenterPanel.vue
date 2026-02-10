<template>
  <section class="panel">
    <div v-if="loading" class="panel-loading">
      <div class="spinner"></div>
      <p>번역 데이터 로딩 중...</p>
    </div>
    <template v-else>
      <h2 class="panel-title">번역 데이터</h2>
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
  translationData: { type: Object, default: null },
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
      item.linkId.replace("translation-", "")
    );
    const isMatch = props.hoveredLink.affectedTags.some((tag) => {
      const normalizedTag = normalizeFieldPath(tag);
      if (
        normalizedItemId.includes(normalizedTag) ||
        normalizedTag.includes(normalizedItemId)
      ) {
        return true;
      }
      return false;
    });
    return isMatch;
  }
  return false;
};
const getCategoryInfo = (fieldName, categoryHint = "") => {
  const hint = (categoryHint || "").toLowerCase();
  const name = (fieldName || "").toLowerCase();

  if (hint.includes("알레르") || name.includes("allergen")) {
    return { tag: "알레르겐", tone: "chip-warn" };
  }
  if (
    hint.includes("영양") ||
    hint.includes("원재료") ||
    hint.includes("배합") ||
    name.includes("nutrition") ||
    name.includes("ingredient") ||
    name.includes("formulation")
  ) {
    return { tag: "영양 · 단위", tone: "chip-nutrition" };
  }
  if (hint.includes("첨가") || name.includes("additive")) {
    return { tag: "첨가물 · 코드", tone: "chip-amber" };
  }
  if (hint.includes("기한") || hint.includes("유통") || name.includes("date") || name.includes("shelf")) {
    return { tag: "표기 · 기한", tone: "chip-shelflife" };
  }
  if (hint.includes("원산지") || name.includes("origin")) {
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
const flattenArray = (arr, parentKey, categoryInfo, displayLabel) => {
  const result = [];
  if (!Array.isArray(arr) || arr.length === 0) return result;
  arr.forEach((item, idx) => {
    if (typeof item === "object" && item !== null && !Array.isArray(item)) {
      for (const [key, value] of Object.entries(item)) {
        result.push({
          label: `${displayLabel || parentKey}[${idx + 1}] - ${key}:`,
          value: String(value),
          tag: categoryInfo.tag,
          tone: categoryInfo.tone,
          linkId: `translation-${parentKey}-${idx}-${key}`,
        });
      }
    } else {
      result.push({
        label: `${displayLabel || parentKey}[${idx + 1}]:`,
        value: String(item),
        tag: categoryInfo.tag,
        tone: categoryInfo.tone,
        linkId: `translation-${parentKey}-${idx}`,
      });
    }
  });
  return result;
};
const items = computed(() => {
  if (!props.translationData) {
    return [];
  }
  const fields = props.translationData.fields || props.translationData;
  if (!fields || typeof fields !== "object") {
    return [];
  }
  const result = [];
  let index = 0;

  const pushItem = (label, value, categoryInfo, linkId) => {
    const formattedValue = formatValue(value);
    if (formattedValue !== null) {
      result.push({
        id: `translation-${index++}`,
        label,
        value: formattedValue,
        tag: categoryInfo.tag,
        tone: categoryInfo.tone,
        linkId,
      });
    }
  };

  for (const [fieldKey, fieldValue] of Object.entries(fields)) {
    console.log(`:mag: Processing field: ${fieldKey}`, fieldValue);
    const categoryInfo = getCategoryInfo(fieldKey, fieldValue?.category);
    const displayLabel = fieldValue?.label || fieldKey;
    const normalizedKey = normalizeFieldPath(fieldKey) || fieldKey;

    // translation 서비스가 반환하는 { value, category, label } 구조 우선 처리
    if (fieldValue && typeof fieldValue === "object" && "value" in fieldValue) {
      const actualValue = fieldValue.value;
      if (Array.isArray(actualValue)) {
        const flattened = flattenArray(
          actualValue,
          normalizedKey,
          categoryInfo,
          displayLabel
        );
        flattened.forEach((item) =>
          result.push({ id: `translation-${index++}`, ...item })
        );
        continue;
      }
      if (actualValue && typeof actualValue === "object") {
        for (const [subKey, subValue] of Object.entries(actualValue)) {
          if (Array.isArray(subValue)) {
            const flattened = flattenArray(
              subValue,
              `${normalizedKey}-${subKey}`,
              categoryInfo,
              `${displayLabel} - ${subKey}`
            );
            flattened.forEach((item) =>
              result.push({ id: `translation-${index++}`, ...item })
            );
          } else if (subValue && typeof subValue === "object") {
            for (const [subSubKey, subSubValue] of Object.entries(subValue)) {
              pushItem(
                `${displayLabel} - ${subKey} - ${subSubKey}:`,
                subSubValue,
                categoryInfo,
                `translation-${normalizedKey}-${subKey}-${subSubKey}`
              );
            }
          } else {
            pushItem(
              `${displayLabel} - ${subKey}:`,
              subValue,
              categoryInfo,
              `translation-${normalizedKey}-${subKey}`
            );
          }
        }
        continue;
      }
      pushItem(
        `${displayLabel}:`,
        actualValue,
        categoryInfo,
        `translation-${normalizedKey}`
      );
      continue;
    }

    // 빈 배열/객체 건너뛰기
    if (
      (Array.isArray(fieldValue) && fieldValue.length === 0) ||
      (typeof fieldValue === "object" &&
        fieldValue !== null &&
        !Array.isArray(fieldValue) &&
        Object.keys(fieldValue).length === 0)
    ) {
      console.log(
        `:black_right_pointing_double_triangle_with_vertical_bar: 빈 데이터 건너뛰기: ${fieldKey}`
      );
      continue;
    }
    if (Array.isArray(fieldValue)) {
      const flattened = flattenArray(
        fieldValue,
        normalizedKey,
        categoryInfo,
        displayLabel
      );
      flattened.forEach((item) =>
        result.push({ id: `translation-${index++}`, ...item })
      );
      continue;
    }
    if (fieldValue && typeof fieldValue === "object") {
      for (const [subKey, subValue] of Object.entries(fieldValue)) {
        if (Array.isArray(subValue)) {
          const flattened = flattenArray(
            subValue,
            `${normalizedKey}-${subKey}`,
            categoryInfo,
            `${displayLabel} - ${subKey}`
          );
          flattened.forEach((item) =>
            result.push({ id: `translation-${index++}`, ...item })
          );
        } else if (subValue && typeof subValue === "object") {
          // 중첩 객체도 펼치기
          for (const [subSubKey, subSubValue] of Object.entries(subValue)) {
            pushItem(
              `${displayLabel} - ${subKey} - ${subSubKey}:`,
              subSubValue,
              categoryInfo,
              `translation-${normalizedKey}-${subKey}-${subSubKey}`
            );
          }
        } else {
          pushItem(
            `${displayLabel} - ${subKey}:`,
            subValue,
            categoryInfo,
            `translation-${normalizedKey}-${subKey}`
          );
        }
      }
    } else {
      pushItem(
        `${displayLabel}:`,
        fieldValue,
        categoryInfo,
        `translation-${normalizedKey}`
      );
    }
  }
  console.log(
    `:white_check_mark: CenterPanel 번역 데이터: ${result.length}개`
  );
  return result;
});
const filteredItems = computed(() =>
  props.selectedTag
    ? items.value.filter((item) => item.tag === props.selectedTag)
    : items.value
);
</script>
