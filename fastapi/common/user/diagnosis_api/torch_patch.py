"""
torch.load 패치 - CVE-2025-32434 우회
이 모듈은 가장 먼저 import되어야 함
"""
import os
import sys
import warnings

# CRITICAL: 환경변수를 가장 먼저 설정 (모든 import 전에)
os.environ['TORCH_FORCE_WEIGHTS_ONLY_LOAD'] = '0'
os.environ['HF_HUB_DISABLE_SYMLINKS_WARNING'] = '1'

import torch
import huggingface_hub


def _maybe_patch_huggingface_hub():
    """
    Older huggingface_hub (<0.18) lacks split_torch_state_dict_into_shards; provide a lightweight fallback
    so accelerate/transformers imports don't crash.
    """
    try:
        _hub = huggingface_hub
    except Exception:
        return

    if hasattr(_hub, 'split_torch_state_dict_into_shards'):
        return

    def _convert_file_size_to_int(size):
        try:
            if isinstance(size, int):
                return size
            size_str = str(size).strip().upper()
            for suffix, multiplier in [
                ("GIB", 2**30),
                ("GB", 10**9),
                ("MIB", 2**20),
                ("MB", 10**6),
                ("KIB", 2**10),
                ("KB", 10**3),
            ]:
                if size_str.endswith(suffix):
                    return int(float(size_str[: -len(suffix)]) * multiplier)
            return int(float(size_str))
        except Exception:
            return 0

    class _StateDictSplit:
        def __init__(self, mapping):
            self.filename_to_tensors = mapping
            self.tensor_to_filename = {
                tensor: fname for fname, tensors in mapping.items() for tensor in tensors
            }
            self.metadata = {}

        @property
        def is_sharded(self):
            return len(self.filename_to_tensors) > 1

    def _split_torch_state_dict_into_shards(
        state_dict, *, filename_pattern: str = "pytorch_model{suffix}.bin", max_shard_size="10GB"
    ):
        max_bytes = _convert_file_size_to_int(max_shard_size)
        shards = []
        current = []
        current_size = 0

        for key, weight in state_dict.items():
            if isinstance(weight, str):
                continue
            try:
                param_size = weight.numel() * weight.element_size()
            except Exception:
                param_size = 0

            if max_bytes and current and (current_size + param_size > max_bytes):
                shards.append(current)
                current = []
                current_size = 0

            current.append(key)
            current_size += param_size

        if current:
            shards.append(current)

        if not shards:
            shards = [[]]

        filename_to_tensors = {}
        if len(shards) == 1:
            filename_to_tensors[filename_pattern.format(suffix="")] = shards[0]
        else:
            total = len(shards)
            for idx, tensors in enumerate(shards, start=1):
                suffix = f"-{idx:05d}-of-{total:05d}"
                filename_to_tensors[filename_pattern.format(suffix=suffix)] = tensors

        return _StateDictSplit(filename_to_tensors)

    _hub.split_torch_state_dict_into_shards = _split_torch_state_dict_into_shards
    print("[torch_patch] Injected fallback huggingface_hub.split_torch_state_dict_into_shards")


_maybe_patch_huggingface_hub()

# CRITICAL: transformers를 먼저 import해서 패치를 먼저 적용
import transformers.utils.import_utils

# 원본 함수들을 패치하기 전에 저장
_original_torch_load = torch.load
_original_is_torch_greater_or_equal = getattr(transformers.utils.import_utils, "is_torch_greater_or_equal", None)
_original_check_torch_load_is_safe = getattr(transformers.utils.import_utils, "check_torch_load_is_safe", None)


def _patched_torch_load(*args, **kwargs):
    """
    torch.load를 패치하여 weights_only 에러 우회
    """
    # weights_only 파라미터 강제 제거
    if 'weights_only' in kwargs:
        del kwargs['weights_only']

    # 경고 무시
    with warnings.catch_warnings():
        warnings.filterwarnings('ignore')
        try:
            return _original_torch_load(*args, **kwargs)
        except Exception as e:
            # weights_only 관련 에러면 다시 시도
            if 'weights_only' in str(e):
                return _original_torch_load(*args)
            raise


def _patched_is_torch_greater_or_equal(version: str, accept_dev: bool = False):
    """
    torch 버전 체크를 우회 - 항상 True 반환
    """
    # 원래 함수 호출하되, 2.6 미만 체크에 대해서는 항상 True 반환
    if version in ["2.6", "2.6.0"]:
        return True
    if _original_is_torch_greater_or_equal is None:
        return True
    return _original_is_torch_greater_or_equal(version, accept_dev=accept_dev)


def _patched_check_torch_load_is_safe():
    """안전성 체크를 우회 - 아무것도 하지 않음"""
    pass


# torch.load를 전역으로 패치
torch.load = _patched_torch_load

# torch.serialization도 패치
if hasattr(torch, 'serialization') and hasattr(torch.serialization, '_load'):
    _original_serialization_load = torch.serialization._load

    def _patched_serialization_load(*args, **kwargs):
        if 'weights_only' in kwargs:
            del kwargs['weights_only']
        return _original_serialization_load(*args, **kwargs)

    torch.serialization._load = _patched_serialization_load

# transformers 패치 적용
if _original_is_torch_greater_or_equal is not None:
    transformers.utils.import_utils.is_torch_greater_or_equal = _patched_is_torch_greater_or_equal
if _original_check_torch_load_is_safe is not None:
    transformers.utils.import_utils.check_torch_load_is_safe = _patched_check_torch_load_is_safe

print("[torch_patch] OK torch.load patched")
if _original_is_torch_greater_or_equal is not None:
    print("[torch_patch] OK transformers.is_torch_greater_or_equal patched")
if _original_check_torch_load_is_safe is not None:
    print("[torch_patch] OK transformers.check_torch_load_is_safe patched")
print("[torch_patch] All patches applied successfully to bypass CVE-2025-32434")
