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

package org.shanoir.ng.processing.repository;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.hibernate.Hibernate;
import org.shanoir.ng.processing.model.DatasetProcessing;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * Repository for dataset processings.
 *
 * @author msimon
 */
public interface DatasetProcessingRepository extends CrudRepository<DatasetProcessing, Long> {

    interface CleanupProcessing {
        Long getId();
        Long getParentId();
        String getComment();
        Integer getProcessingStatus();
        /** Own id for a monitoring, parent id for its children, else null */
        Long getMonitoringId();
        Integer getMonitoringStatus();
        Long getStartDate();
    }

    interface CleanupLink {
        Long getProcessingId();
        Long getDatasetId();
    }

    interface CleanupDataset {
        Long getId();
        Long getProcessingId();
        Long getSourceId();
    }

    @Query(value = "SELECT p.id AS id, p.parent_id AS parentId, p.comment AS comment, "
            + "p.processing_status AS processingStatus, em.id AS monitoringId, "
            + "em.status AS monitoringStatus, em.start_date AS startDate "
            + "FROM dataset_processing p "
            + "LEFT JOIN execution_monitoring em ON em.id = COALESCE(p.parent_id, p.id)", nativeQuery = true)
    List<CleanupProcessing> findCleanupProcessings();

    @Query(value = "SELECT processing_id AS processingId, dataset_id AS datasetId "
            + "FROM input_of_dataset_processing", nativeQuery = true)
    List<CleanupLink> findCleanupInputs();

    @Query(value = "SELECT processing_id AS processingId, dataset_id AS datasetId "
            + "FROM processing_resource WHERE dataset_id IS NOT NULL", nativeQuery = true)
    List<CleanupLink> findCleanupResources();

    @Query(value = "SELECT id AS id, dataset_processing_id AS processingId, source_id AS sourceId "
            + "FROM dataset WHERE dataset_processing_id IS NOT NULL OR source_id IS NOT NULL", nativeQuery = true)
    List<CleanupDataset> findCleanupDatasets();

    /**
     * Find dataset processings by ids.
     *
     * @param ids list of id.
     * @return a list of dataset processing.
     */
    @Query("SELECT processing FROM DatasetProcessing processing "
            + "WHERE processing.id IN :ids ")
    List<DatasetProcessing> findByIds(@Param("ids") List<Long> ids);

    /**
     * Find dataset processings by monitoring id.
     *
     * @param id monitoring id.
     * @return a list of dataset processing.
     */
    @Query("SELECT processing FROM DatasetProcessing processing "
            + "WHERE processing.parent.id = :id ")
    List<DatasetProcessing> findByMonitoringId(@Param("id") Long id);

    /**
     * Find all processings that are linked to given dataset through INPUT_OF_DATASET_PROCESSING table
     *
     * @param datasetId
     * @return
     */
    List<DatasetProcessing> findAllByInputDatasets_Id(Long datasetId);

    /**
     * Find all processings that are linked to the given datasets through INPUT_OF_DATASET_PROCESSING
     * table, in one single query, with the output datasets fetched along
     *
     * @param datasetIds
     * @return
     */
    @EntityGraph(attributePaths = "outputDatasets")
    List<DatasetProcessing> findAllByInputDatasets_IdIn(List<Long> datasetIds);

    /**
     * Find all dataset processing by comment and type.
     *
     * @param comment Comment.
     * @param type Dataset processing type.
     * @return List of dataset processing.
     */
    @NativeQuery("WITH candidates AS ( "
            + "SELECT processing.id AS id "
            + "FROM dataset_processing AS processing "
            + "    INNER JOIN execution_monitoring AS monitoring ON monitoring.id = processing.id "
            + "WHERE processing.dataset_processing_type = :type "
            + "    AND processing.comment LIKE :comment "
            + "    AND monitoring.name LIKE '%post_processing' "
            + "    AND monitoring.status = 1), "
            + "processing_inputs AS ( "
            + "SELECT proc.id AS processing_id, "
            + "    proc.parent_id AS monitoring_id, "
            + "    GROUP_CONCAT(inputs.dataset_id ORDER BY inputs.dataset_id) AS input_signature "
            + "FROM input_of_dataset_processing AS inputs "
            + "    INNER JOIN dataset_processing proc ON proc.id = inputs.processing_id"
            + "    INNER JOIN candidates c ON c.id = proc.parent_id "
            + "GROUP BY proc.id ), "
            + "ranked AS ( "
            + "SELECT pi.processing_id AS id, "
            + "    ROW_NUMBER() OVER (PARTITION BY pi.input_signature ORDER BY monitoring.start_date DESC) AS rn "
            + "FROM processing_inputs pi "
            + "    INNER JOIN execution_monitoring monitoring ON monitoring.id = pi.monitoring_id) "
            + "SELECT id FROM ranked WHERE rn = 1 ORDER BY id")
    List<Long> findIdsByCommentAndDatasetProcessingTypeWithStatusFinished(@Param("comment") String comment, @Param("type") int type);

    /**
     * Find all processings that are linked to given monitoring through parent_id column
     *
     * @param monitoringId
     * @return
     */
    @NativeQuery("SELECT DISTINCT processing.id FROM dataset_processing as processing "
            + "WHERE processing.parent_id = :monitoringId")
    List<Long> findAllIdsByMonitoringId(@Param("monitoringId") Long monitoringId);

    List<DatasetProcessing> findAllByParentId(Long id);

    /**
     * Find all processings that are linked to given examinations
     *
     * @param examinationIds
     * @return
     */
    @NativeQuery("SELECT DISTINCT processing.id FROM dataset_processing as processing "
            + "INNER JOIN input_of_dataset_processing as input ON processing.id=input.processing_id "
            + "INNER JOIN dataset as dataset ON dataset.id=input.dataset_id "
            + "INNER JOIN dataset_acquisition as acquisition ON acquisition.id=dataset.dataset_acquisition_id "
            + "WHERE acquisition.examination_id IN (:examinationIds)")
    List<Long> findAllIdsByExaminationIds(@Param("examinationIds") List<Long> examinationIds);

    @Query("SELECT processing FROM DatasetProcessing processing "
            + "LEFT JOIN FETCH processing.inputDatasets "
            + "LEFT JOIN FETCH processing.parent "
            + "WHERE processing.id = :id")
    Optional<DatasetProcessing> findByIdWithParentAndInputs(@Param("id") Long id);

    @Query("SELECT processing FROM DatasetProcessing processing "
            + "LEFT JOIN FETCH processing.inputDatasets "
            + "WHERE processing.id = :id")
    Optional<DatasetProcessing> findByIdWithInputs(@Param("id") Long id);

    @Query("SELECT processing FROM DatasetProcessing processing "
            + "LEFT JOIN FETCH processing.outputDatasets "
            + "WHERE processing.id = :id")
    Optional<DatasetProcessing> findByIdWithOutputs(@Param("id") Long id);

    @Query("SELECT processing FROM DatasetProcessing processing "
            + "LEFT JOIN FETCH processing.outputDatasets "
            + "LEFT JOIN FETCH processing.inputDatasets "
            + "WHERE processing.id = :id")
    Optional<DatasetProcessing> findByIdWithInputsAndOutputs(@Param("id") Long id);

    @Query("SELECT DISTINCT processing FROM DatasetProcessing processing "
            + "LEFT JOIN FETCH processing.inputDatasets "
            + "WHERE processing.id IN :ids")
    List<DatasetProcessing> findByIdsWithInputs(@Param("ids") List<Long> ids);

    /**
     * inputDatasets and outputDatasets are both bags, so Hibernate refuses to fetch them both
     * within a single query (MultipleBagFetchException) : inputDatasets is fetched by the query,
     * outputDatasets is initialized right after, while the session is still open.
     *
     * @param ids
     * @return
     */
    @Transactional(readOnly = true)
    default List<DatasetProcessing> findByIdsWithInputsAndOutputs(List<Long> ids) {
        List<DatasetProcessing> processings = findByIdsWithInputs(ids);
        processings.forEach(processing -> Hibernate.initialize(processing.getOutputDatasets()));
        return processings;
    }

    /**
     * Same as findByIdsWithInputsAndOutputs, with the expressions and files of every input and
     * output dataset initialized too. OSIV being disabled, the returned processings are detached :
     * everything the download walks through has to be loaded here.
     *
     * @param ids
     * @return
     */
    @Transactional(readOnly = true)
    default List<DatasetProcessing> findByIdsWithInputsAndOutputsAndDatasetFiles(List<Long> ids) {
        List<DatasetProcessing> processings = findByIdsWithInputsAndOutputs(ids);
        processings.forEach(processing ->
                Stream.concat(processing.getInputDatasets().stream(), processing.getOutputDatasets().stream())
                        .forEach(dataset -> dataset.getDatasetExpressions()
                                .forEach(expression -> Hibernate.initialize(expression.getDatasetFiles()))));
        return processings;
    }

    @Query("SELECT DISTINCT p FROM DatasetProcessing p "
            + "JOIN FETCH p.inputDatasets "
            + "WHERE EXISTS (SELECT i FROM p.inputDatasets i WHERE i.id = :inputId)")
    List<DatasetProcessing> findByInputIdWithInputs(@Param("inputId") Long inputId);

    /**
     * Find all identifying fields for a given processing id
     *
     * @param processingId
     * @return
     */
    @NativeQuery("SELECT processing.monitoring_index as monitoringIndex, monitoring.identifier as monitoringIdentifier FROM dataset_processing as processing "
            + "INNER JOIN dataset_processing as parent on parent.id = processing.parent_id "
            + "INNER JOIN execution_monitoring as monitoring on monitoring.id = parent.id "
            + "WHERE processing.id = :processingId")
    IdentificationData findIdentificationDataFromProcessingId(@Param("processingId") Long processingId);

    interface IdentificationData {
        Long getMonitoringIndex();
        String getMonitoringIdentifier();
    }

    @Transactional(readOnly = true)
    default List<DatasetProcessing> findAllByInputDatasets_IdInWithOutputsAndDatasetFile(List<Long> datasetIds) {
        List<DatasetProcessing> processings = findAllByInputDatasets_IdIn(datasetIds);
        processings.forEach(processing -> {
            processing.getOutputDatasets().forEach(ds -> {
                Hibernate.initialize(ds.getDatasetExpressions());
                ds.getDatasetExpressions().forEach(de ->
                        Hibernate.initialize(de.getDatasetFiles()));
            });
        });
        return processings;
    }

    @Query(value = "SELECT distinct dp.comment FROM DatasetProcessing AS dp "
            + "JOIN ProcessingResource AS pr ON pr.processing = dp "
            + "WHERE pr.resourceId = :resourceId")
    String findTypeByResourceId(@Param("resourceId") String resourceId);

}
