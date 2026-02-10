package com.labelable.backend.dto.fastapi;

import com.labelable.backend.dto.document.DocumentMatchItem;

import java.util.List;

public record DocumentMatchResponse(List<DocumentMatchItem> matches) { }
