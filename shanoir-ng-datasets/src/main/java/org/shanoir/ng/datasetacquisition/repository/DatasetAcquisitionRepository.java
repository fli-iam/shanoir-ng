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

package org.shanoir.ng.datasetacquisition.repository;

import java.util.List;
import java.util.Optional;

import org.hibernate.Hibernate;
import org.shanoir.ng.datasetacquisition.dto.DatasetAcquisitionForRightsProjection;
import org.shanoir.ng.datasetacquisition.model.DatasetAcquisition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.PagingAndSortingRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * Repository for dataset acquisition.
 *
 * @author msimon
 *
 */
public interface DatasetAcquisitionRepository extends PagingAndSortingRepository<DatasetAcquisition, Long>, CrudRepository<DatasetAcquisition, Long>, DatasetAcquisitionRepositoryCustom  {

    List<DatasetAcquisition> findByStudyCardId(Long studyCardId);

    Page<DatasetAcquisition> findByStudyCardId(Long studyCardId, Pageable pageable);

    List<DatasetAcquisition> findDistinctByDatasetsIdIn(Long[] datasetIds);

    boolean existsByStudyCard_Id(Long studyCardId);

    List<DatasetAcquisition> findBySourceId(Long sourceId);

    List<DatasetAcquisition> findByExaminationId(Long examinationId);

    DatasetAcquisition findBySourceIdAndExaminationStudy_Id(Long sourceId, Long studyId);

    @NativeQuery("SELECT id FROM dataset_acquisition acq "
            + "WHERE acq.examination_id = :examinationId")
    List<Long> findIdsByExaminationId(@Param("examinationId") Long examinationId);

    @Query("""
        SELECT DISTINCT
            da.id              AS id,
            ex.study.id        AS studyId,
            ex.centerId        AS centerId
        FROM DatasetAcquisition da
            LEFT JOIN da.examination ex
        WHERE da.id IN :acquisitionIds
            """)
    List<DatasetAcquisitionForRightsProjection> findAllForRightsById(@Param("acquisitionIds") List<Long> acquisitionIds);

    @Query("SELECT da FROM DatasetAcquisition da "
            + "LEFT JOIN FETCH da.datasets d "
            + "LEFT JOIN FETCH d.originMetadata "
            + "WHERE da.examination.id = :examinationId "
            + "AND da.seriesInstanceUID = :seriesInstanceUID")
    Optional<DatasetAcquisition> findByExaminationAndSeriesInstanceUIDWithDatasets(
            @Param("examinationId") Long examinationId,
            @Param("seriesInstanceUID") String seriesInstanceUID);

    @Query("SELECT da FROM DatasetAcquisition da "
            + "LEFT JOIN FETCH da.datasets "
            + "WHERE da.id = :id")
    Optional<DatasetAcquisition> findByIdWithDatasets(@Param("id") Long id);

    @Query("SELECT da FROM DatasetAcquisition da WHERE da.datasets IS EMPTY")
    List<DatasetAcquisition> findEmpty();

    @Query("SELECT da FROM DatasetAcquisition da "
            + "WHERE da.datasets IS EMPTY AND da.examination.study.id = :studyId")
    List<DatasetAcquisition> findEmptyByStudyId(@Param("studyId") Long studyId);

    /**
     * Get the acquisitions having id greather than param
     *
     * @param idThreshold
     * @return
     */
    List<DatasetAcquisition> findByIdGreaterThan(Long idThreshold);

    @NativeQuery("SELECT id FROM dataset_acquisition acq "
            + "WHERE acq.examination_id = :examId "
            + "AND acq.id IN (:acqIdList)")
    List<Long> findIdsFromIdsListWithExamId(@Param("examId") Long examId, @Param("acqIdList") List<Long> acqIdList);

    @Query("SELECT da FROM DatasetAcquisition da "
            + "LEFT JOIN FETCH da.datasets "
            + "WHERE da.examination.id = :examinationId "
            + "ORDER BY COALESCE(da.sortingIndex, 0)")
    List<DatasetAcquisition> findByExaminationIdWithDatasets(@Param("examinationId") Long examinationId);

    @Query("SELECT da FROM DatasetAcquisition da "
            + "LEFT JOIN FETCH da.datasets "
            + "WHERE da.id IN :ids")
    List<DatasetAcquisition> findByIdsWithDatasets(@Param("ids") List<Long> ids);

    @Transactional(readOnly = true)
    default List<DatasetAcquisition> findByIdsWithDatasetsAndCopies(List<Long> ids) {
        List<DatasetAcquisition> acquisitions = findByIdsWithDatasets(ids);
        acquisitions.forEach(acq -> Hibernate.initialize(acq.getCopies()));
        return acquisitions;
    }

    @Transactional(readOnly = true)
    default Optional<DatasetAcquisition> findByIdsWithDatasetsAndCopies(Long id) {
        DatasetAcquisition acquisition = findByIdWithDatasets(id).orElse(null);
        if  (acquisition == null) {
            return null;
        }
        Hibernate.initialize(acquisition.getCopies());
        return Optional.of(acquisition);
    }

    @Transactional(readOnly = true)
    default List<DatasetAcquisition> findByIdsWithDatasetExpressions(List<Long> ids) {
        List<DatasetAcquisition> acquisitions = findByIdsWithDatasets(ids);
        acquisitions.forEach(acq ->
                acq.getDatasets().forEach(ds -> Hibernate.initialize(ds.getDatasetExpressions()))
        );
        return acquisitions;
    }

    @Transactional(readOnly = true)
    default Optional<DatasetAcquisition> findByIdWithDatasetsAndDatasetFiles(Long id) {
        Optional<DatasetAcquisition> acquisition = findByIdWithDatasets(id);
        acquisition.ifPresent(acq ->
                acq.getDatasets().forEach(ds -> {
                    Hibernate.initialize(ds.getDatasetExpressions());
                    ds.getDatasetExpressions().forEach(de ->
                            Hibernate.initialize(de.getDatasetFiles()));
                })
        );
        return acquisition;
    }

    @Transactional(readOnly = true)
    default List<DatasetAcquisition> findByExaminationIdWithDatasetsAndDatasetFiles(Long id) {
        List<DatasetAcquisition> acquisitions = findByExaminationIdWithDatasets(id);
        acquisitions.forEach(acq ->
                acq.getDatasets().forEach(ds -> {
                    Hibernate.initialize(ds.getDatasetExpressions());
                    ds.getDatasetExpressions().forEach(de ->
                            Hibernate.initialize(de.getDatasetFiles()));
                })
        );
        return acquisitions;
    }

}
