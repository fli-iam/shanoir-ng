/**
 * Shanoir NG - Import, manage and share neuroimaging data
 * Copyright (C) 2009-2019 Inria - https://www.inria.fr/
 * Contact us on https://project.inria.fr/shanoir/
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see https://www.gnu.org/licenses/gpl-3.0.html
 */
package org.shanoir.ng.dataset.repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.hibernate.Hibernate;
import org.shanoir.ng.dataset.dto.DatasetForRightsProjection;
import org.shanoir.ng.dataset.dto.DatasetLight;
import org.shanoir.ng.dataset.dto.DatasetStudyCenter;
import org.shanoir.ng.dataset.modality.EegDataset;
import org.shanoir.ng.dataset.modality.MrDataset;
import org.shanoir.ng.dataset.model.Dataset;
import org.shanoir.ng.dataset.model.DatasetRightsDTO;
import org.shanoir.ng.dataset.model.OverallStatistics;
import org.shanoir.ng.shared.paging.PageImpl;
import org.shanoir.ng.tag.model.StudyTag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.PagingAndSortingRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface DatasetRepository extends PagingAndSortingRepository<Dataset, Long>, JpaRepository<Dataset, Long> {

    @NativeQuery("""
            SELECT EXISTS (
            SELECT 1
            FROM dataset ds
            JOIN dataset_acquisition acq
                    ON acq.id = ds.dataset_acquisition_id
            JOIN examination ex
                    ON ex.id = acq.examination_id
            WHERE ds.source_id = :datasetParentId
            AND ex.study_id = :studyId
            )
            """)
    Integer existsBySourceIdAndStudyId(@Param("datasetParentId") Long datasetParentId, @Param("studyId") Long studyId);

    Iterable<Dataset> findByDatasetAcquisitionExaminationStudy_IdIn(Iterable<Long> studyIds, Sort sort);

    Iterable<Dataset> findByDatasetAcquisition_Examination_Study_Id(Long studyId);

    int countByDatasetAcquisition_Examination_Study_Id(Long studyId);

    @NativeQuery("SELECT ds.id FROM dataset ds "
            + "INNER JOIN dataset_acquisition acq ON ds.dataset_acquisition_id = acq.id "
            + "INNER JOIN examination ex ON acq.examination_id = ex.id "
            + "WHERE ex.study_id = :studyId")
    List<Long> findIdsByStudyId(@Param("studyId") Long studyId);

    @NativeQuery("SELECT ds.id FROM dataset ds "
            + "WHERE ds.subject_id IN (:subjectIds)")
    List<Long> findIdsBySubjectIdIn(@Param("subjectIds") List<Long> subjectIds);

    List<Dataset> findByDatasetAcquisitionId(Long acquisitionId);

    int countByDatasetAcquisitionId(Long acquisitionId);

    @NativeQuery("SELECT ds.id FROM dataset ds "
            + "LEFT JOIN dataset_acquisition acq ON ds.dataset_acquisition_id = acq.id "
            + "WHERE acq.examination_id = :examId "
            + "UNION "
            + "SELECT ds.id FROM dataset ds "
            + "LEFT JOIN dataset_processing processing ON ds.dataset_processing_id = processing.id "
            + "LEFT JOIN input_of_dataset_processing tempo ON tempo.processing_id = processing.id "
            + "LEFT JOIN dataset inputs ON tempo.dataset_id = inputs.id "
            + "LEFT JOIN dataset_acquisition inputAcq ON inputs.dataset_acquisition_id = inputAcq.id "
            + "WHERE inputAcq.examination_id = :examId")
    List<Long> findDatasetAndOutputByExaminationId(@Param("examId") Long examId);

    @Query("SELECT expr.datasetExpressionFormat, SUM(expr.size) FROM DatasetExpression expr "
            + "WHERE expr.dataset.datasetAcquisition.examination.study.id = :studyId AND expr.size IS NOT NULL "
            + "GROUP BY expr.datasetExpressionFormat")
    List<Object[]> findExpressionSizesByStudyIdGroupByFormat(@Param("studyId") Long studyId);

    @Query("SELECT expr.dataset.datasetAcquisition.examination.study.id, expr.datasetExpressionFormat, SUM(expr.size) FROM DatasetExpression expr "
            + "WHERE expr.dataset.datasetAcquisition.examination.study.id in (:studyIds) AND expr.size IS NOT NULL "
            + "GROUP BY expr.dataset.datasetAcquisition.examination.study.id, expr.datasetExpressionFormat")
    List<Object[]> findExpressionSizesTotalByStudyIdGroupByFormat(@Param("studyIds") List<Long> studyIds);

    @Query("SELECT SUM(expr.size) FROM DatasetExpression expr WHERE expr.size IS NOT NULL")
    Long findDatasetsExpressionSizesSum();

    boolean existsByTagsContains(StudyTag tag);

    @Query("""
            SELECT DISTINCT
                ds.id                      AS id,
                ex.study.id                AS studyId,
                ex.centerId                AS centerId,
                relSt.id                   AS relatedStudiesIds
            FROM DatasetProcessing dp
                JOIN dp.inputDatasets ds
                LEFT JOIN ds.datasetAcquisition da
                LEFT JOIN da.examination ex
                LEFT JOIN ds.relatedStudies relSt
            WHERE dp.id IN :processingIds
            """)
    List<DatasetForRightsProjection> findAllInputsByProcessingId(@Param("processingIds") List<Long> processingIds);

    @Query("SELECT new org.shanoir.ng.dataset.dto.DatasetLight( "
            + "ds.id, dm.name, TYPE(ds), "
            + "COALESCE(s.id, s2.id), COALESCE(s.name, s2.name), "
            + "COALESCE(sub.id, sub2.id), COALESCE(sub.name, sub2.name), "
            + "ds.creationDate, "
            + "(CASE WHEN EXISTS (SELECT 1 FROM DatasetProcessing p JOIN p.inputDatasets d WHERE d.id = ds.id) THEN true ELSE false END), "
            + "e.centerId) "
            + "FROM Dataset ds "
            + "LEFT JOIN ds.originMetadata dm "
            + "LEFT JOIN ds.datasetAcquisition da "
            + "LEFT JOIN da.examination e "
            + "LEFT JOIN e.study s "
            + "LEFT JOIN e.subject sub "
            + "LEFT JOIN Subject sub2 ON sub2.id = ds.subjectId "
            + "LEFT JOIN sub2.study s2 "
            + "WHERE ds.id IN :ids ")
    List<DatasetLight> findAllLightById(@Param("ids") List<Long> ids);

    // select rd.study_id from related_datasets rd where dataset_id = ?1
    @Query("""
            SELECT DISTINCT
                      ds.id                      AS id,
                      COALESCE(ex.study.id, dp.studyId) AS studyId,
                      COALESCE(ex.centerId, ex2.centerId) AS centerId,
                      relSt.id                   AS relatedStudiesIds
            FROM Dataset ds
            LEFT JOIN ds.datasetAcquisition da
                  LEFT JOIN da.examination ex
                  LEFT JOIN ds.datasetProcessing dp
                  LEFT JOIN dp.inputDatasets inputDs
                  LEFT JOIN inputDs.datasetAcquisition da2
                  LEFT JOIN da2.examination ex2
            LEFT JOIN ds.relatedStudies relSt
            WHERE ds.id IN :ids
            """)
    List<DatasetForRightsProjection> findDatasetsForRights(@Param("ids") List<Long> datasetIds);

    @Query("SELECT new org.shanoir.ng.dataset.dto.DatasetLight( "
            + "ds.id, dm.name, TYPE(ds), "
            + "s.id, s.name, "
            + "sub.id, sub.name, "
            + "ds.creationDate, "
            + "(CASE WHEN EXISTS (SELECT 1 FROM DatasetProcessing p JOIN p.inputDatasets d WHERE d.id = ds.id) THEN true ELSE false END), "
            + "e.centerId) "
            + "FROM Dataset ds "
            + "LEFT JOIN ds.originMetadata dm "
            + "LEFT JOIN ds.datasetAcquisition da "
            + "LEFT JOIN da.examination e "
            + "LEFT JOIN e.study s "
            + "LEFT JOIN e.subject sub "
            + "WHERE s.id = :studyId")
    List<DatasetLight> findAllLightByStudyId(@Param("studyId") Long studyId);

    @Transactional
    @Modifying
    @NativeQuery("CALL computeOverallStatistics()")
    void computeOverallStatistics();

    @Modifying
    @Transactional
    @NativeQuery("UPDATE overall_statistics os SET os.storage_size = :totalStorageVolume WHERE os.stats_date = CURDATE()")
    void addTotalStorageVolume(@Param("totalStorageVolume") Long totalStorageVolume);

    @Query(value = "SELECT os from OverallStatistics os WHERE os.statsDate = (SELECT MAX(os2.statsDate) FROM OverallStatistics os2)")
    List<OverallStatistics> getOverallStatistics();

    @Query("SELECT new org.shanoir.ng.dataset.dto.DatasetStudyCenter("
            + "ds.id, ex.study.id, ex.centerId) "
            + "FROM Dataset ds "
            + "LEFT JOIN ds.datasetAcquisition da "
            + "LEFT JOIN da.examination ex "
            + "WHERE da.id in :acquisitionIds "
            + "OR ex.id in :examinationIds")
    Set<DatasetStudyCenter> getDatasetsByAcquisitionAndExaminationIds(
            @Param("acquisitionIds") List<Long> acquisitionIds,
            @Param("examinationIds") List<Long> examinationIds);

    @Query("""
            SELECT new org.shanoir.ng.dataset.model.DatasetRightsDTO(
                d.id,
                e.centerId,
                dp.studyId,
                e.study.id
            )
            FROM Dataset d
            LEFT JOIN d.datasetProcessing dp
            LEFT JOIN d.datasetAcquisition da
            LEFT JOIN da.examination e
            WHERE d.id = :id
            """)
    DatasetRightsDTO findRightsDtoBaseById(@Param("id") Long id);

    @Query("""
            SELECT rs.id FROM Dataset d JOIN d.relatedStudies rs WHERE d.id = :id
            """)
    Set<Long> findRelatedStudyIds(@Param("id") Long id);

    @NativeQuery("SELECT ds.id FROM dataset ds "
            + "JOIN dataset_metadata AS meta ON ds.updated_metadata_id = meta.id "
            + "WHERE ds.dataset_acquisition_id IN (:acquisitionIds) "
            + "AND (:filter = '' OR meta.name LIKE :filter)")
    List<Long> findFilteredIdsByDatasetAcquisitionIdIn(@Param("acquisitionIds") List<Long> acquisitionIds, @Param("filter") String filter);

    @NativeQuery("SELECT ds.id FROM dataset ds "
            + "JOIN dataset_metadata AS meta ON ds.updated_metadata_id = meta.id "
            + "WHERE ds.dataset_acquisition_id = :acquisitionId "
            + "AND (:filter = '' OR meta.name LIKE :filter)")
    List<Long> findFilteredIdsByDatasetAcquisitionId(@Param("acquisitionId") Long acquisitionId, @Param("filter") String filter);

    @NativeQuery("SELECT dataset.id FROM dataset "
            + "JOIN dataset_acquisition acq ON acq.id = dataset.dataset_acquisition_id "
            + "WHERE acq.examination_id = :examinationId")
    List<Long> findIdsByExaminationId(@Param("examinationId") Long examinationId);

    @Query("SELECT DISTINCT de.dataset.id FROM DatasetExpression de WHERE de.dataset.id IN :ids")
    Set<Long> findDatasetIdsHavingExpressions(@Param("ids") List<Long> ids);

    /**
     * @return pairs of (dataset id, file path) for the files of the given datasets
     */
    @Query("SELECT df.datasetExpression.dataset.id, df.path FROM DatasetFile df "
            + "WHERE df.datasetExpression.dataset.id IN :ids ORDER BY df.id")
    List<Object[]> findDatasetIdsAndFilePaths(@Param("ids") List<Long> ids);

    /**
     * @return pairs of (dataset id, file path) for the files of the given dataset
     */
    @Query("SELECT df.path FROM DatasetFile df "
            + "WHERE df.datasetExpression.dataset.id = :id ORDER BY df.id LIMIT 1")
    String findDatasetIdAndFilePath(@Param("id")Long id);

    @Query("SELECT dataset FROM Dataset dataset "
            + "WHERE dataset.datasetProcessing.id in :idList")
    List<Dataset> findByProcessingIdIn(@Param("idList") List<Long> idList);

    @Query("SELECT ds FROM DatasetProcessing dp "
            + "JOIN dp.inputDatasets ds "
            + "WHERE dp.id = :id AND ds.datasetAcquisition.id = :acqId")
    List<Dataset> findInputsOfProcessingIdBySerieId(@Param("id") Long id, @Param("acqId") Long acqId);

    @Query("SELECT dataset FROM Dataset dataset "
            + "JOIN FETCH dataset.datasetProcessing AS dp "
            + "JOIN FETCH dp.inputDatasets "
            + "WHERE dataset.id = :id")
    Dataset findByIdWithProcessingAncestors(@Param("id") Long id);

    @Query("SELECT dataset FROM Dataset dataset "
            + "JOIN FETCH dataset.datasetProcessing AS dp "
            + "JOIN FETCH dp.inputDatasets "
            + "WHERE dataset.id in :ids")
    List<Dataset> findByIdsWithProcessingAncestors(@Param("ids") List<Long> ids);

    @Query("SELECT dataset FROM Dataset dataset "
            + "LEFT JOIN FETCH dataset.relatedStudies "
            + "LEFT JOIN FETCH dataset.datasetProcessing "
            + "LEFT JOIN FETCH dataset.datasetAcquisition AS acq "
            + "LEFT JOIN FETCH acq.examination "
            + "WHERE dataset.id = :id")
    Dataset findByIdWithExaminationRelationsAndRelatedStudies(@Param("id") Long id);

    @Query("SELECT dataset FROM Dataset dataset "
            + "LEFT JOIN FETCH dataset.datasetProcessing "
            + "WHERE dataset.id = :id")
    Optional<Dataset> findByIdWithDatasetProcessing(@Param("id") Long id);

    // NOTE: the name says "ById" but the query filters on subjectId; see remarks
    @Query("SELECT dataset FROM Dataset dataset "
            + "LEFT JOIN FETCH dataset.tags "
            + "WHERE dataset.subjectId = :subjectId")
    Dataset findByIdWithTags(@Param("subjectId") Long subjectId);

    boolean existsBySourceId(Long sourceId);

    @Query("SELECT dataset FROM Dataset dataset "
            + "WHERE dataset.subjectId = :subjectId")
    List<Dataset> findBySubjectId(@Param("subjectId") Long subjectId);

    @Query("SELECT dataset FROM Dataset dataset "
            + "LEFT JOIN FETCH dataset.datasetProcessing AS dp "
            + "LEFT JOIN FETCH dp.inputDatasets "
            + "LEFT JOIN FETCH dataset.datasetAcquisition AS acq "
            + "LEFT JOIN FETCH acq.examination "
            + "LEFT JOIN FETCH dataset.originMetadata "
            + "LEFT JOIN FETCH dataset.updatedMetadata "
            + "WHERE dataset.id = :id")
    Optional<Dataset> findByIdWithProcessingAncestorsAndExaminationAndMetadata(@Param("id") Long id);

    @Query("SELECT dataset FROM Dataset dataset "
            + "JOIN FETCH dataset.datasetProcessing AS dp "
            + "JOIN FETCH dp.inputDatasets "
            + "JOIN FETCH dataset.datasetAcquisition AS acq "
            + "JOIN FETCH acq.examination "
            + "WHERE dataset.id in :ids")
    List<Dataset> findByIdsWithProcessingAncestorsAndExamination(@Param("ids") List<Long> ids);

    @Query("SELECT dataset FROM Dataset dataset "
            + "LEFT JOIN FETCH dataset.datasetProcessing AS dp "
            + "LEFT JOIN FETCH dp.inputDatasets "
            + "LEFT JOIN FETCH dataset.datasetAcquisition AS acq "
            + "LEFT JOIN FETCH acq.examination e "
            + "WHERE acq.id = :acquisitionId")
    List<Dataset> findByAcquisitionIdWithProcessingAncestorsAndExamination(@Param("acquisitionId") Long acquisitionId);

    @Query("SELECT dataset FROM Dataset dataset "
            + "JOIN FETCH dataset.datasetProcessing AS dp "
            + "JOIN FETCH dp.inputDatasets "
            + "JOIN FETCH dataset.datasetAcquisition AS acq "
            + "JOIN FETCH acq.examination e "
            + "WHERE acq.id = :studyCardId")
    List<Dataset> findByStudyCardIdWithProcessingAncestorsAndExamination(@Param("studyCardId") Long studyCardId);

    @Query("SELECT dataset FROM Dataset dataset "
            + "JOIN FETCH dataset.datasetProcessing AS dp "
            + "JOIN FETCH dp.inputDatasets "
            + "JOIN FETCH dataset.datasetAcquisition AS acq "
            + "JOIN FETCH acq.examination e "
            + "WHERE acq.id = :studyCardId "
            + "AND e.study.id IN :studyIds")
    List<Dataset> findByStudyCardIdAndStudyIdsWithProcessingAncestorsAndExamination(@Param("studyCardId") Long studyCardId, @Param("studyIds") List<Long> studyIds);

    @Query("SELECT dataset FROM Dataset dataset "
            + "LEFT JOIN FETCH dataset.datasetProcessing AS dp "
            + "LEFT JOIN FETCH dp.inputDatasets "
            + "LEFT JOIN FETCH dataset.datasetAcquisition AS acq "
            + "LEFT JOIN FETCH acq.examination e "
            + "WHERE e.id = :examinationId")
    List<Dataset> findByExaminationIdWithProcessingAncestorsAndExamination(@Param("examinationId") Long examinationId);

    @Query("SELECT dataset FROM Dataset dataset "
            + "JOIN FETCH dataset.datasetProcessing AS dp "
            + "JOIN FETCH dp.inputDatasets "
            + "JOIN FETCH dataset.datasetAcquisition AS acq "
            + "JOIN FETCH acq.examination e "
            + "WHERE e.study.id IN :studyIds "
            + "ANd dataset.id IN :ids")
    List<Dataset> findByIdsAndStudyIdsWithProcessingAncestorsAndExamination(@Param("studyIds") List<Long> studyIds, @Param("ids") List<Long> ids);

    @Query(value = "SELECT d FROM Dataset AS d "
            + "LEFT JOIN FETCH d.datasetExpressions de "
            + "LEFT JOIN FETCH d.datasetAcquisition AS acq "
            + "LEFT JOIN FETCH acq.examination e "
            + "LEFT JOIN FETCH d.originMetadata "
            + "LEFT JOIN FETCH d.updatedMetadata "
            + "WHERE d.id = :id")
    Optional<Dataset> findByIdWithDatasetExpressionAndExaminationAndMetadata(@Param("id") Long id);

    @Query(value = "SELECT d FROM Dataset AS d "
            + "LEFT JOIN FETCH d.datasetExpressions de "
            + "LEFT JOIN FETCH d.datasetAcquisition AS acq "
            + "LEFT JOIN FETCH acq.examination e "
            + "LEFT JOIN FETCH d.originMetadata "
            + "LEFT JOIN FETCH d.updatedMetadata "
            + "WHERE acq.id = :id")
    List<Dataset> findByAcquisitionIdWithDatasetExpressionAndExaminationAndMetadata(@Param("id") Long id);

    @Query(value = "SELECT d FROM Dataset AS d "
            + "LEFT JOIN FETCH d.datasetExpressions de "
            + "LEFT JOIN FETCH d.datasetAcquisition AS acq "
            + "LEFT JOIN FETCH acq.examination e "
            + "LEFT JOIN FETCH d.originMetadata "
            + "LEFT JOIN FETCH d.updatedMetadata "
            + "WHERE e.study.id = :id")
    List<Dataset> findByStudyIdWithDatasetExpressionAndExaminationAndMetadata(@Param("id") Long id);

    @Query(value = "SELECT d FROM Dataset AS d "
            + "LEFT JOIN FETCH d.datasetExpressions de "
            + "LEFT JOIN FETCH d.datasetAcquisition AS acq "
            + "LEFT JOIN FETCH acq.examination e "
            + "LEFT JOIN FETCH d.originMetadata "
            + "LEFT JOIN FETCH d.updatedMetadata "
            + "WHERE e.id = :id")
    List<Dataset> findByExaminationIdWithDatasetExpressionAndExaminationAndMetadata(@Param("id") Long id);

    @Query(value = "SELECT d FROM Dataset AS d "
            + "LEFT JOIN FETCH d.datasetExpressions "
            + "WHERE d.id IN :idList")
    List<Dataset> findByIdsWithDatasetExpression(@Param("idList") List<Long> idList);

    @Query(value = "SELECT d FROM Dataset AS d "
            + "LEFT JOIN FETCH d.datasetExpressions "
            + "JOIN ProcessingResource AS p ON d.id = p.dataset.id "
            + "WHERE p.resourceId = :resourceId")
    List<Dataset> findByResourceIdWithDatasetExpression(@Param("resourceId") String resourceId);

    @Query(value = "SELECT d FROM Dataset AS d "
            + "JOIN ProcessingResource AS p ON d.id = p.dataset.id "
            + "WHERE p.resourceId = :resourceId")
    List<Dataset> findByResourceId(@Param("resourceId") String resourceId);

    @Query(value = "SELECT d.id FROM Dataset d",
            countQuery = "SELECT COUNT(d) FROM Dataset d")
    Page<Long> findAllIds(Pageable pageable);

    @Query(value = "SELECT d.id FROM Dataset d")
    List<Long> findAllIds(Sort sort);

    default Page<Dataset> findAllWithProcessingAncestorsAndExamination(Pageable pageable) {
        Page<Long> idPage = findAllIds(pageable);
        List<Dataset> datasetList = findByIdsWithProcessingAncestorsAndExamination(idPage.getContent());
        return new PageImpl<>(datasetList, pageable, idPage.getTotalElements());
    }

    default Page<Dataset> findByStudyIdsWithProcessingAncestorsAndExamination(List<Long> studyIds, Pageable pageable) {
        Page<Long> idPage = findAllIds(pageable);
        List<Dataset> datasetList = findByIdsAndStudyIdsWithProcessingAncestorsAndExamination(idPage.getContent(), studyIds);
        return new PageImpl<>(datasetList, pageable, idPage.getTotalElements());
    }

    default List<Dataset> findByStudyIdsWithProcessingAncestorsAndExamination(List<Long> studyIds, Sort sort) {
        return findByIdsAndStudyIdsWithProcessingAncestorsAndExamination(findAllIds(sort), studyIds);
    }

    @Transactional(readOnly = true)
    default List<Dataset> findByAcquisitionIdWithDatasetFilesAndExaminationAndMetadata(Long acquisitionId) {
        List<Dataset> datasets = findByAcquisitionIdWithDatasetExpressionAndExaminationAndMetadata(acquisitionId);
        datasets.forEach(d ->
                d.getDatasetExpressions().forEach(de ->
                    Hibernate.initialize(de.getDatasetFiles())
                )
        );
        return datasets;
    }

    @Transactional(readOnly = true)
    default List<Dataset> findByExaminationIdWithDatasetFilesAndExaminationAndMetadata(Long examinationId) {
        List<Dataset> datasets = findByExaminationIdWithDatasetExpressionAndExaminationAndMetadata(examinationId);
        datasets.forEach(d ->
                d.getDatasetExpressions().forEach(de -> {
                    Hibernate.initialize(de.getDatasetFiles());
                })
        );
        return datasets;
    }

    @Transactional(readOnly = true)
    default List<Dataset> findByStudyIdWithDatasetFilesAndExaminationAndMetadata(Long studyId) {
        List<Dataset> datasets = findByStudyIdWithDatasetExpressionAndExaminationAndMetadata(studyId);
        datasets.forEach(d ->
                d.getDatasetExpressions().forEach(de -> {
                    Hibernate.initialize(de.getDatasetFiles());
                })
        );
        return datasets;
    }

    @Transactional(readOnly = true)
    default Optional<Dataset> findByIdWithDatasetFilesAndExaminationAndMetadata(Long id) {
        Optional<Dataset> dataset = findByIdWithDatasetExpressionAndExaminationAndMetadata(id);
        dataset.ifPresent(d ->
                d.getDatasetExpressions().forEach(de -> {
                    Hibernate.initialize(de.getDatasetFiles());
                })
        );
        return dataset;
    }

    @Transactional(readOnly = true)
    default List<Dataset> findByIdsWithDatasetFilesAndExaminationAndMetadata(List<Long> ids) {
        List<Dataset> datasets = findByIdsWithDatasetExpression(ids);
        datasets.forEach(d ->
                d.getDatasetExpressions().forEach(de -> {
                    Hibernate.initialize(de.getDatasetFiles());
                })
        );
        return datasets;
    }

    @Transactional(readOnly = true)
    default List<Dataset> findByResourceIdWithDatasetFiles(String id) {
        List<Dataset> datasets = findByResourceIdWithDatasetExpression(id);
        datasets.forEach(d ->
                d.getDatasetExpressions().forEach(de -> {
                    Hibernate.initialize(de.getDatasetFiles());
                })
        );
        return datasets;
    }

    @Transactional(readOnly = true)
    default EegDataset findByIdWithEegData(Long id) {
        EegDataset eegDataset = (EegDataset) findById(id).orElse(null);
        if (eegDataset == null) {
            return null;
        }

        Hibernate.initialize(eegDataset.getChannels());
        Hibernate.initialize(eegDataset.getChannels());
        return eegDataset;
    }

    @Transactional(readOnly = true)
    default MrDataset findByIdWithMrData(Long id) {
        MrDataset mrDataset = (MrDataset) findById(id).orElse(null);

        Hibernate.initialize(mrDataset.getEchoTime());
        Hibernate.initialize(mrDataset.getFlipAngle());
        Hibernate.initialize(mrDataset.getInversionTime());
        Hibernate.initialize(mrDataset.getRepetitionTime());
        return mrDataset;
    }
}
