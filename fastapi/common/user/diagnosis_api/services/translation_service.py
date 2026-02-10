from typing import Any

from openai import OpenAI

from diagnosis_api.services.field_mappings import get_field_category, get_field_label
from settings import get_settings


# 국가별 언어 매핑
COUNTRY_LANGUAGE = {
    "KR": "ko",
    "EU": "en",
    "US": "en",
    "JP": "ja",
    "CN": "zh",
}


def _contains_korean(text: str) -> bool:
    """간단한 한글 포함 여부 체크."""
    if not isinstance(text, str):
        return False
    import re

    return re.search(r"[가-힣ㄱ-ㅎㅏ-ㅣ]", text) is not None


def _translate_value(value: Any, target_lang: str, api_key: str) -> Any:
    """
    값에 한글이 남아 있을 때 단건 번역 (배치 번역 실패 대비).

    - 문자열: 한글 포함 시 OpenAI로 번역
    - 리스트/딕셔너리: 재귀 처리 (딕셔너리 키도 영어로 변환)
    """
    try:
        if not api_key:
            return value

        if isinstance(value, str):
            if _contains_korean(value):
                return _translate_text_with_openai(value, target_lang, api_key)
            return value

        if isinstance(value, list):
            return [_translate_value(item, target_lang, api_key) for item in value]

        if isinstance(value, dict):
            translated: dict[str, Any] = {}
            for k, v in value.items():
                new_key = (
                    _translate_field_key(k, target_lang, api_key)
                    if _contains_korean(k)
                    else k
                )
                translated[new_key] = _translate_value(v, target_lang, api_key)
            return translated

        return value
    except Exception:
        # 번역 실패 시 원본 유지 (로그는 상위 호출부에서 처리)
        return value


def _translate_text_with_openai(text: str, target_lang: str, api_key: str) -> str:
    """OpenAI API를 사용한 실제 번역"""
    if not api_key:
        return text

    try:
        client = OpenAI(api_key=api_key)

        lang_names = {
            "ko": "Korean",
            "en": "English",
            "ja": "Japanese",
            "zh": "Chinese",
        }
        target_lang_name = lang_names.get(target_lang, "English")

        response = client.chat.completions.create(
            model="gpt-4o-mini",
            messages=[
                {
                    "role": "system",
                    "content": f"You are a professional translator. Translate the given text to {target_lang_name}. Only return the translated text without any explanation.",
                },
                {"role": "user", "content": text},
            ],
            temperature=0.3,
        )

        return response.choices[0].message.content.strip()
    except Exception as e:
        print(f"[Translation Error] {e}")
        return text


def _translate_field_key(key: str, target_lang: str, api_key: str) -> str:
    """필드 키를 영어로 번역 (snake_case 형식)"""
    if not api_key:
        return key

    try:
        client = OpenAI(api_key=api_key)
        response = client.chat.completions.create(
            model="gpt-4o-mini",
            messages=[
                {
                    "role": "system",
                    "content": "You are a translator. Translate Korean field names to English in snake_case format. Only return the translated field name without explanation. Examples: '에너지_kcal' -> 'energy_kcal', '원재료명_목록' -> 'ingredients_list', '제품명_영문' -> 'product_name_english'"
                },
                {"role": "user", "content": key}
            ],
            temperature=0.1,
        )
        translated_key = response.choices[0].message.content.strip()
        # snake_case 형식 보장
        translated_key = translated_key.lower().replace(" ", "_").replace("-", "_")
        return translated_key
    except Exception as e:
        print(f"[Key Translation Error] {e}")
        return key


def translate_schema(schema: dict[str, Any], target_country: str, openai_api_key: str = None) -> dict[str, Any]:
    """
    스키마 내 필드 키와 값을 target_country 언어로 번역 (배치 처리로 최적화)

    Args:
        schema: 변환된 스키마
        target_country: 대상 국가 코드
        openai_api_key: OpenAI API 키

    Returns:
        번역된 스키마 (필드 키와 값 모두 번역됨)
    """
    target_lang = COUNTRY_LANGUAGE.get(target_country, "en")

    # 한국어 → 한국어는 번역 불필요 (카테고리만 추가)
    if target_lang == "ko":
        fields = schema.get("fields", {})
        fields_with_meta = {}
        for key, value in fields.items():
            category = get_field_category(key)
            field_label = get_field_label(key, target_country)
            fields_with_meta[key] = {
                "value": value,
                "category": category,
                "label": field_label
            }
        return {
            "schema_version": schema.get("schema_version", "v1"),
            "target_country": target_country,
            "target_language": target_lang,
            "fields": fields_with_meta,
        }

    # OpenAI API 키가 없으면 환경변수에서 가져오기
    if not openai_api_key:
        openai_api_key = get_settings().openai_api_key

    if not openai_api_key:
        # API 키 없으면 번역 생략 (카테고리만 추가)
        fields = schema.get("fields", {})
        fields_with_meta = {}
        for key, value in fields.items():
            category = get_field_category(key)
            field_label = get_field_label(key, target_country)
            fields_with_meta[key] = {
                "value": value,
                "category": category,
                "label": field_label
            }
        return {
            "schema_version": schema.get("schema_version", "v1"),
            "target_country": target_country,
            "target_language": target_lang,
            "fields": fields_with_meta,
        }

    fields = schema.get("fields", {})

    # 배치 번역: 모든 키와 값을 한 번에 번역
    try:
        client = OpenAI(api_key=openai_api_key)

        lang_names = {"ko": "Korean", "en": "English", "ja": "Japanese", "zh": "Chinese"}
        target_lang_name = lang_names.get(target_lang, "English")

        # JSON 형식으로 한 번에 번역 요청
        translation_request = {
            "keys": list(fields.keys()),
            "values": {}
        }

        # 모든 필드를 번역 요청에 포함 (빈 값 포함)
        for key, value in fields.items():
            if isinstance(value, str):
                translation_request["values"][key] = value
            elif isinstance(value, list):
                # 빈 리스트도 포함
                translation_request["values"][key] = [item for item in value if isinstance(item, str)]
            elif isinstance(value, dict):
                # 빈 dict도 포함
                translation_request["values"][key] = {k: v for k, v in value.items() if isinstance(v, str)}
            else:
                # 기타 타입 (숫자, bool 등)도 포함
                translation_request["values"][key] = value

        prompt = f"""Translate the following Korean food label data to {target_lang_name}.
Return a JSON object with:
- "keys": object mapping each Korean key to English snake_case
- "values": object mapping each Korean key to its translated value

Input:
{translation_request}

Requirements:
- Keys should be in English snake_case format
- Translate all string values to {target_lang_name}
- Preserve numbers and non-string types as-is
- Return ONLY valid JSON, no explanation"""

        response = client.chat.completions.create(
            model="gpt-4o-mini",
            messages=[
                {"role": "system", "content": f"You are a professional translator. Translate Korean food labels to {target_lang_name}. Return only valid JSON."},
                {"role": "user", "content": prompt}
            ],
            temperature=0.1,
            response_format={"type": "json_object"}
        )

        result = eval(response.choices[0].message.content.strip())
        key_translations = result.get("keys", {})
        value_translations = result.get("values", {})

        # 번역 결과 조합 (카테고리 정보 포함)
        # 모든 입력 필드를 반드시 포함 (빈 값도 포함)
        translated = {}
        for key, value in fields.items():
            translated_key = key_translations.get(key, key).lower().replace(" ", "_").replace("-", "_")

            # 여전히 한글 키가 남아 있으면 단건 번역 시도 (예: 배치 번역 실패)
            if _contains_korean(translated_key):
                translated_key = _translate_field_key(translated_key, target_lang, openai_api_key)

            # 카테고리 정보 추가
            category = get_field_category(translated_key)
            field_label = get_field_label(translated_key, target_country)

            # 값 번역 (타입별 처리)
            if isinstance(value, str):
                translated_value = value_translations.get(key, value)
            elif isinstance(value, list):
                translated_list = value_translations.get(key, value)  # 기본값을 원본으로
                if isinstance(translated_list, list):
                    translated_value = translated_list
                else:
                    translated_value = value  # 빈 리스트 포함
            elif isinstance(value, dict):
                translated_dict = value_translations.get(key, value)  # 기본값을 원본으로
                if isinstance(translated_dict, dict):
                    translated_value = translated_dict
                else:
                    translated_value = value  # 빈 dict 포함
            else:
                # 숫자, bool, None 등은 그대로 유지
                translated_value = value

            # 번역 결과에 한글이 남아 있으면 단건 번역으로 보정
            if _contains_korean(translated_value):
                translated_value = _translate_value(translated_value, target_lang, openai_api_key)

            # value + 메타정보 구조로 변경 (모든 필드 포함)
            translated[translated_key] = {
                "value": translated_value,
                "category": category,
                "label": field_label
            }

        print(f"[Translation] Batch translated {len(fields)} fields in one API call")

        return {
            "schema_version": schema.get("schema_version", "v1"),
            "target_country": target_country,
            "target_language": target_lang,
            "fields": translated,
        }

    except Exception as e:
        print(f"[Translation Error] Batch translation failed: {e}")
        # 폴백: 원본 반환 (카테고리 추가)
        fields_with_meta = {}
        for key, value in fields.items():
            category = get_field_category(key)
            field_label = get_field_label(key, target_country)
            fields_with_meta[key] = {
                "value": value,
                "category": category,
                "label": field_label
            }
        return {
            "schema_version": schema.get("schema_version", "v1"),
            "target_country": target_country,
            "target_language": target_lang,
            "fields": fields_with_meta,
        }
