package com.labelable.repository;

import com.labelable.entity.LabelData;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public interface LabelDataRepository extends JpaRepository<LabelData, Long> {

    List<LabelData> findByProjectId(Long projectId);

    @Modifying
    @Transactional
    @Query("DELETE FROM LabelData l WHERE l.project.id = :projectId")
    void deleteByProjectId(@Param("projectId") Long projectId);

    /**
     * 섹션 ID로 라벨 데이터 조회
     */
    Optional<LabelData> findBySectionId(String sectionId);

    /**
     * 프로젝트의 불일치 항목만 조회
     */
    List<LabelData> findByProjectIdAndHasConflict(Long projectId, Boolean hasConflict);

    /**
     * 프로젝트의 카테고리별 조회
     */
    List<LabelData> findByProjectIdAndCategory(Long projectId, String category);
}
