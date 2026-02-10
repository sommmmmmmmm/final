package com.labelable.repository;

import com.labelable.entity.CanonicalData;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CanonicalDataRepository extends JpaRepository<CanonicalData, Long> {

    /**
     * 프로젝트의 모든 Canonical 데이터 조회 (최신순)
     */
    List<CanonicalData> findByProjectIdOrderByCreatedAtDesc(Long projectId);

    /**
     * 파이프라인의 Canonical 데이터 조회
     */
    Optional<CanonicalData> findByPipelineId(Long pipelineId);

    /**
     * 프로젝트의 승인 상태별 조회
     */
    List<CanonicalData> findByProjectIdAndApprovalStatus(Long projectId, String approvalStatus);

    /**
     * 프로젝트의 최신 Canonical 데이터 조회
     */
    Optional<CanonicalData> findFirstByProjectIdOrderByCreatedAtDesc(Long projectId);

    /**
     * 프로젝트의 승인된 Canonical 데이터 개수
     */
    long countByProjectIdAndApprovalStatus(Long projectId, String approvalStatus);

    /**
     * 프로젝트의 모든 Canonical 데이터 삭제
     */
    void deleteByProjectId(Long projectId);
}