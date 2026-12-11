-- Shanoir NG - Import, manage and share neuroimaging data
-- Copyright (C) 2009-2019 Inria - https://www.inria.fr/
-- Contact us on https://project.inria.fr/shanoir/
--
-- This program is free software: you can redistribute it and/or modify
-- it under the terms of the GNU General Public License as published by
-- the Free Software Foundation, either version 3 of the License, or
-- (at your option) any later version.
--
-- You should have received a copy of the GNU General Public License
-- along with this program. If not, see https://www.gnu.org/licenses/gpl-3.0.html
USE datasets;

DROP PROCEDURE IF EXISTS getStatisticsSize;

DELIMITER //
CREATE PROCEDURE getStatisticsSize(IN studyNameInRegExp VARCHAR(255), IN studyNameOutRegExp VARCHAR(255), IN subjectNameInRegExp VARCHAR(255), IN subjectNameOutRegExp VARCHAR(255)) BEGIN
SELECT COUNT(1) AS total_count
FROM
    (SELECT 'patient_id',
            'shanoir_name',
            'double_hash',
            'study_id',
            'study_name',
            'sequence_id',
            'norm_sequence_name',
            'sequence_name',
            'examination_id',
            'series_number'
     UNION ALL SELECT subject.id AS patient_id,
                      subject.name AS shanoir_name,
                      subject.identifier AS double_hash,
                      study.id AS study_id,
                      study.name AS study_name,
                      dataset.id AS sequence_id,
                      dataset_metadata.name AS norm_sequence_name,
                      dataset_metadata.comment AS sequence_name,
                      examination.id AS examination_id,
                      dataset_acquisition.sorting_index AS series_number
     FROM dataset
              LEFT JOIN dataset_acquisition ON (dataset_acquisition.id = dataset.dataset_acquisition_id)
              LEFT JOIN dataset_metadata ON (dataset_metadata.id = dataset.updated_metadata_id)
              LEFT JOIN mr_dataset_acquisition ON (mr_dataset_acquisition.id = dataset_acquisition.id)
              LEFT JOIN examination ON (examination.id = dataset_acquisition.examination_id)
              LEFT JOIN studies.subject AS subject ON (subject.id = examination.subject_id)
              LEFT JOIN studies.study AS study ON (study.id = examination.study_id)
     WHERE subject.name rlike if(subjectNameInRegExp IS NULL
                               OR subjectNameInRegExp = '', '.*', subjectNameInRegExp)
     AND subject.name NOT rlike if(subjectNameOutRegExp IS NULL
                                   OR subjectNameOutRegExp = '', '^\b\B$', subjectNameOutRegExp)
     AND study.name rlike if(studyNameInRegExp IS NULL
                             OR studyNameInRegExp = '', '.*', studyNameInRegExp)
     AND study.name NOT rlike if(studyNameOutRegExp IS NULL
                                 OR studyNameOutRegExp = '', '^\b\B$', studyNameOutRegExp)) AS full_query; END //
DELIMITER ;

DROP PROCEDURE IF EXISTS getStatistics;

-- Full version (all columns).
-- execution:
--   'NOT PROCESSED' : no processing for the examination,
--                     OR the dataset was imported after the latest processing ran
--   'IGNORED'       : processed, but the latest processing wrote no property on this dataset
--   JSON            : execution details and properties

DELIMITER //
CREATE PROCEDURE getStatistics(IN studyNameInRegExp VARCHAR(255), IN studyNameOutRegExp VARCHAR(255), IN subjectNameInRegExp VARCHAR(255), IN subjectNameOutRegExp VARCHAR(255), IN lastDatasetId BIGINT, IN blocSize INT) BEGIN

DROP TEMPORARY TABLE IF EXISTS tmp_page;
DROP TEMPORARY TABLE IF EXISTS tmp_exam_proc;
DROP TEMPORARY TABLE IF EXISTS tmp_exec;

CREATE TEMPORARY TABLE tmp_page (
    id BIGINT PRIMARY KEY,
    examination_id BIGINT,
    import_date DATETIME,
    KEY (examination_id)
);

CREATE TEMPORARY TABLE tmp_exam_proc (
    examination_id BIGINT PRIMARY KEY,
    proc_id BIGINT
);

CREATE TEMPORARY TABLE tmp_exec (
    dataset_id BIGINT PRIMARY KEY,
    execution LONGTEXT
);

-- Step 1: the datasets of this page (filters unchanged).
INSERT INTO tmp_page (id, examination_id, import_date)
SELECT d.id, da.examination_id, COALESCE(da.import_date, d.creation_date)
FROM dataset AS d
         JOIN dataset_acquisition AS da ON da.id = d.dataset_acquisition_id
         JOIN examination AS e ON e.id = da.examination_id
         JOIN studies.subject AS s ON s.id = e.subject_id
         JOIN studies.study AS st ON st.id = e.study_id
WHERE d.id > lastDatasetId
  AND s.name IS NOT NULL
  AND st.name IS NOT NULL
  AND (subjectNameInRegExp IS NULL OR subjectNameInRegExp = '' OR s.name RLIKE subjectNameInRegExp)
  AND (subjectNameOutRegExp IS NULL OR subjectNameOutRegExp = '' OR s.name NOT RLIKE subjectNameOutRegExp)
  AND (studyNameInRegExp IS NULL OR studyNameInRegExp = '' OR st.name RLIKE studyNameInRegExp)
  AND (studyNameOutRegExp IS NULL OR studyNameOutRegExp = '' OR st.name NOT RLIKE studyNameOutRegExp)
ORDER BY d.id
    LIMIT blocSize;

-- Step 2: latest processing per examination, computed once per examination.
INSERT INTO tmp_exam_proc (examination_id, proc_id)
SELECT acq.examination_id, MAX(p.dataset_processing_id)
FROM (SELECT DISTINCT examination_id FROM tmp_page WHERE examination_id IS NOT NULL) AS ex
         JOIN dataset_acquisition acq ON acq.examination_id = ex.examination_id
         JOIN dataset d2 ON d2.dataset_acquisition_id = acq.id
         JOIN dataset_property p ON p.dataset_id = d2.id
GROUP BY acq.examination_id;

-- Step 3: execution value per dataset of the page.
INSERT INTO tmp_exec (dataset_id, execution)
SELECT pg.id,
       CASE
           WHEN proc.id IS NULL THEN 'NOT PROCESSED'
           WHEN pg.import_date > proc.processing_date THEN 'NOT PROCESSED'
           WHEN COUNT(prop.id) = 0 THEN 'IGNORED'
           ELSE JSON_OBJECT(
                   'execution_name', exe.name,
                   'status', CASE
                                 WHEN exe.status = 0 THEN 'RUNNING'
                                 WHEN exe.status = 1 THEN 'FINISHED'
                                 WHEN exe.status = 2 THEN 'EXECUTION_FAILED'
                                 WHEN exe.status = 4 THEN 'KILLED'
                                 ELSE 'UNKNOWN'
                       END,
                   'processing_date', proc.processing_date,
                   'version', exe.pipeline_identifier,
                   'properties', JSON_ARRAYAGG(
                           CASE
                               WHEN prop.name IS NOT NULL
                                   THEN JSON_OBJECT(prop.name, prop.value)
                               END
                                 )
                )
           END
FROM tmp_page pg
         LEFT JOIN tmp_exam_proc ep ON ep.examination_id = pg.examination_id
         LEFT JOIN dataset_processing proc ON proc.id = ep.proc_id
         LEFT JOIN dataset_property prop ON prop.dataset_processing_id = proc.id AND prop.dataset_id = pg.id
         LEFT JOIN execution_monitoring exe ON exe.id = proc.id
GROUP BY pg.id, pg.import_date, proc.id, exe.name, exe.status, proc.processing_date, exe.pipeline_identifier;

-- Step 4: the result (header on the first call, then one row per dataset).
SELECT 'patient_id',
       'shanoir_name',
       'double_hash',
       'birthname1',
       'birthname2',
       'birthname3',
       'lastname1',
       'lastname2',
       'lastname3',
       'firstname1',
       'firstname2',
       'firstname3',
       'birthdate1',
       'sex',
       'birth_year',
       'study_id',
       'study_name',
       'sequence_id',
       'norm_sequence_name',
       'sequence_name',
       'center_id',
       'center',
       'center_postcode',
       'center_city',
       'device_manufacturer',
       'device_model',
       'device_field_strength',
       'device_serial_number',
       'examination_id',
       'examination_date',
       'acquisition_id',
       'source_id',
       'import_date',
       'creation_date',
       'series_number',
       'protocol_type',
       'dicom_size_mo',
       'execution'
FROM DUAL
WHERE lastDatasetId = 0
UNION ALL
(SELECT subject.id AS patient_id,
        subject.name AS shanoir_name,
        subject.identifier AS double_hash,
        pseudonymus_hash_values.birth_name_hash1 AS birthname1,
        pseudonymus_hash_values.birth_name_hash2 AS birthname2,
        pseudonymus_hash_values.birth_name_hash3 AS birthname3,
        pseudonymus_hash_values.last_name_hash1 AS lastname1,
        pseudonymus_hash_values.last_name_hash2 AS lastname2,
        pseudonymus_hash_values.last_name_hash3 AS lastname3,
        pseudonymus_hash_values.first_name_hash1 AS firstname1,
        pseudonymus_hash_values.first_name_hash2 AS firstname2,
        pseudonymus_hash_values.first_name_hash3 AS firstname3,
        pseudonymus_hash_values.birth_date_hash AS birthdate1,
        (CASE subject.sex
             WHEN 1 THEN 'M'
             ELSE 'F'
            END) AS sex,
     year(subject.birth_date) AS birth_year,
     study.id AS study_id,
     study.name AS study_name,
     dataset.id AS sequence_id,
     dataset_metadata.name AS norm_sequence_name,
     dataset_metadata.comment AS sequence_name,
     center.id AS center_id,
     center.name AS center,
     center.postal_code AS center_postcode,
     center.city AS center_city,
     manufacturer.name AS device_manufacturer,
     manufacturer_model.name AS device_model,
     manufacturer_model.magnetic_field AS device_field_strength,
     acquisition_equipment.serial_number AS device_serial_number,
     examination.id AS examination_id,
     date(examination.examination_date) AS examination_date,
     dataset_acquisition.id AS acquisition_id,
     dataset.source_id AS source_id,
     date(dataset_acquisition.import_date) AS import_date,
     date(dataset.creation_date) AS creation_date,
     dataset_acquisition.sorting_index AS series_number,
     mr_protocol_metadata.name AS protocol_type,

     (SELECT sum(de.size)/1000000
     FROM dataset_expression AS de
     WHERE de.dataset_id = dataset.id
     AND de.dataset_expression_format = 6) AS dicom_size_mo,

     ex.execution AS execution
 FROM tmp_page pg
     JOIN dataset ON (dataset.id = pg.id)
     LEFT JOIN tmp_exec ex ON (ex.dataset_id = pg.id)
     LEFT JOIN dataset_acquisition ON (dataset_acquisition.id = dataset.dataset_acquisition_id)
     LEFT JOIN dataset_metadata ON (dataset_metadata.id = dataset.updated_metadata_id)
     LEFT JOIN mr_dataset_acquisition ON (mr_dataset_acquisition.id = dataset_acquisition.id)
     LEFT JOIN mr_protocol ON (mr_protocol.id = mr_dataset_acquisition.mr_protocol_id)
     LEFT JOIN mr_protocol_metadata ON (mr_protocol_metadata.id = mr_protocol.id)
     LEFT JOIN studies.acquisition_equipment AS acquisition_equipment ON (acquisition_equipment.id = dataset_acquisition.acquisition_equipment_id)
     LEFT JOIN studies.manufacturer_model AS manufacturer_model ON (manufacturer_model.id = acquisition_equipment.manufacturer_model_id)
     LEFT JOIN studies.manufacturer AS manufacturer ON (manufacturer.id = manufacturer_model.manufacturer_id)
     LEFT JOIN examination ON (examination.id = dataset_acquisition.examination_id)
     LEFT JOIN studies.subject AS subject ON (subject.id = examination.subject_id)
     LEFT JOIN studies.study AS study ON (study.id = examination.study_id)
     LEFT JOIN studies.center AS center ON (center.id = examination.center_id)
     LEFT JOIN studies.pseudonymus_hash_values AS pseudonymus_hash_values ON (pseudonymus_hash_values.id = subject.pseudonymus_hash_values_id)
 ORDER BY dataset.id
     LIMIT blocSize);

DROP TEMPORARY TABLE IF EXISTS tmp_page;
DROP TEMPORARY TABLE IF EXISTS tmp_exam_proc;
DROP TEMPORARY TABLE IF EXISTS tmp_exec;

END //
DELIMITER ;