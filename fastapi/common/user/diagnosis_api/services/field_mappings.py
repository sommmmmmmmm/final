"""
필드 ID → UI 라벨, 카테고리 매핑 테이블
"""

# 필드 ID → (영문 라벨, 한국어 카테고리) 매핑
FIELD_LABEL_MAP = {
    # 제품 기본 정보
    "product_name": ("Product Name", "기본정보"),
    "product_basic_info": ("Product Basic Info", "기본정보"),
    "제품명": ("Product Name", "기본정보"),
    "제품명_영문": ("Product Name (English)", "기본정보"),
    "제품명_한글": ("Product Name (Korean)", "기본정보"),

    # 원재료 / 성분
    "ingredient_specification_list": ("Ingredients", "성분·원재료"),
    "원재료명": ("Ingredients", "성분·원재료"),
    "원재료명_목록": ("Ingredients List", "성분·원재료"),
    "formulation_table": ("Formulation Table", "성분·원재료"),

    # 알레르겐
    "allergen_statement": ("Allergens", "알레르겐"),
    "알레르겐": ("Allergens", "알레르겐"),

    # 영양 정보
    "sheet_nutritional_analysis_results": ("Nutritional Analysis", "영양·단위"),
    "sheet_general_analysis": ("General Analysis", "영양·단위"),
    "영양성분": ("Nutrition Facts", "영양·단위"),
    "영양성분표": ("Nutrition Table", "영양·단위"),

    # 제조 / 유통기한
    "manufacture_date": ("Manufacture Date", "표시·기한"),
    "제조일자": ("Manufacture Date", "표시·기한"),
    "shelf_life": ("Shelf Life", "표시·기한"),
    "유통기한": ("Expiration Date", "표시·기한"),
    "최소보존기한": ("Best Before Date", "표시·기한"),

    # COA 정보
    "sheet_product_coa_basic_info": ("COA Basic Info", "기본정보"),
    "sheet_specification_optional_items": ("Specification Optional Items", "기본정보"),

    # 기타
    "storage_conditions": ("Storage Conditions", "표시·기한"),
    "보관방법": ("Storage Method", "표시·기한"),

    # 원산지/제조국가
    "country_of_manufacture": ("Country of Manufacture", "원산지·공장"),
    "제조국가": ("제조국가", "원산지·공장"),
}


def get_field_label(field_id: str, target_country: str = "US") -> str:
    """
    필드 ID → 타겟 국가 언어 라벨

    Args:
        field_id: 내부 필드 ID (예: ingredient_specification_list)
        target_country: 타겟 국가 (US, EU, JP, CN 등)

    Returns:
        UI에 표시할 필드명 (영어)
    """
    label, _ = FIELD_LABEL_MAP.get(field_id, (field_id, "기타"))

    # 나중에 국가별로 다른 언어 반환 가능
    # if target_country == "JP":
    #     return jp_label
    # elif target_country == "CN":
    #     return cn_label

    return label


def get_field_category(field_id: str) -> str:
    """
    필드 ID → 카테고리 (한국어 UI 탭용)

    Args:
        field_id: 내부 필드 ID

    Returns:
        카테고리명 (한국어)
    """
    _, category = FIELD_LABEL_MAP.get(field_id, (field_id, "기타"))
    return category


def get_field_section(field_id: str) -> str:
    """
    필드 ID → 섹션 (상단 탭용, 현재는 category와 동일)
    """
    return get_field_category(field_id)
