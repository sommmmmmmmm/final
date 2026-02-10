package com.labelable.repository;

import com.labelable.entity.Pipeline;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PipelineRepository extends JpaRepository<Pipeline, Long> {

    /**
     * Pipeline 조회 시 Project와 User를 한 번에 가져오기 (N+1 문제 해결)
     */
    @Query("SELECT p FROM Pipeline p " +
           "JOIN FETCH p.project pr " +
           "JOIN FETCH pr.user " +
           "WHERE p.id = :id")
    Optional<Pipeline> findByIdWithProjectAndUser(@Param("id") Long id);

    /**
     * 프로젝트의 모든 Pipeline 조회 (Fetch Join)
     */
    @Query("SELECT p FROM Pipeline p " +
           "JOIN FETCH p.project pr " +
           "JOIN FETCH pr.user " +
           "WHERE pr.id = :projectId " +
           "ORDER BY p.createdAt DESC")
    List<Pipeline> findByProjectIdWithFetch(@Param("projectId") Long projectId);

    /**
     * 사용자의 모든 Pipeline 조회 (Fetch Join)
     */
    @Query("SELECT p FROM Pipeline p " +
           "JOIN FETCH p.project pr " +
           "JOIN FETCH pr.user u " +
           "WHERE u.email = :userEmail " +
           "ORDER BY p.createdAt DESC")
    List<Pipeline> findByUserEmailWithFetch(@Param("userEmail") String userEmail);

    /**
     * 상태별 Pipeline 조회 (Fetch Join)
     */
    @Query("SELECT p FROM Pipeline p " +
           "JOIN FETCH p.project pr " +
           "JOIN FETCH pr.user " +
           "WHERE p.status = :status " +
           "ORDER BY p.createdAt DESC")
    List<Pipeline> findByStatusWithFetch(@Param("status") String status);

    /**
     * 기존 메서드들 (하위 호환성)
     */
    List<Pipeline> findByProjectId(Long projectId);
    
    List<Pipeline> findByStatus(String status);

    // ============================================
    // ✅ 번역 & 진단용 메서드 추가
    // ============================================

    /**
     * 프로젝트의 가장 최근 TRANSLATION 파이프라인 조회 (Fetch Join)
     * TranslationController에서 사용
     */
    @Query("SELECT p FROM Pipeline p " +
           "JOIN FETCH p.project pr " +
           "WHERE pr.id = :projectId " +
           "AND p.pipelineType = :pipelineType " +
           "ORDER BY p.createdAt DESC")
    Optional<Pipeline> findTopByProjectIdAndPipelineTypeOrderByCreatedAtDesc(
            @Param("projectId") Long projectId, 
            @Param("pipelineType") String pipelineType);

    /**
     * 프로젝트의 특정 타입 파이프라인 전체 조회 (Fetch Join)
     */
    @Query("SELECT p FROM Pipeline p " +
           "JOIN FETCH p.project pr " +
           "WHERE pr.id = :projectId " +
           "AND p.pipelineType = :pipelineType " +
           "ORDER BY p.createdAt DESC")
    List<Pipeline> findByProjectIdAndPipelineTypeOrderByCreatedAtDesc(
            @Param("projectId") Long projectId, 
            @Param("pipelineType") String pipelineType);

    /**
     * 프로젝트의 특정 타입 & 상태 파이프라인 조회 (Fetch Join)
     */
    @Query("SELECT p FROM Pipeline p " +
           "JOIN FETCH p.project pr " +
           "WHERE pr.id = :projectId " +
           "AND p.pipelineType = :pipelineType " +
           "AND p.status = :status " +
           "ORDER BY p.createdAt DESC")
    Optional<Pipeline> findTopByProjectIdAndPipelineTypeAndStatusOrderByCreatedAtDesc(
            @Param("projectId") Long projectId,
            @Param("pipelineType") String pipelineType,
            @Param("status") String status);
}