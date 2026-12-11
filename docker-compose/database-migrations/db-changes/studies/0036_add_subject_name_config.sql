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

-- Configuration of the subject name pattern of a study (issue #3614). The regex checked on
-- subject creation is built from it by the studies microservice, with the current study name
-- and center prefixes. A null subject_name_prefix_type means that the study has no pattern.
ALTER TABLE `study_extra_details`
  ADD COLUMN `subject_name_prefix_type` varchar(20) DEFAULT NULL,
  ADD COLUMN `subject_name_separator` varchar(10) DEFAULT NULL,
  ADD COLUMN `subject_name_id_length` int DEFAULT NULL,
  ADD COLUMN `subject_name_id_type` varchar(20) DEFAULT NULL,
  ADD COLUMN `subject_name_use_center_prefix` bit(1) DEFAULT NULL;

-- Custom name prefixes, used when subject_name_prefix_type is CUSTOM
CREATE TABLE `study_extra_details_subject_name_prefix` (
  `study_extra_details_id` bigint(20) NOT NULL,
  `prefix_order` int NOT NULL,
  `prefix` varchar(255) NOT NULL,
  PRIMARY KEY (`study_extra_details_id`, `prefix_order`),
  CONSTRAINT `fk_subject_name_prefix_extra_details` FOREIGN KEY (`study_extra_details_id`)
    REFERENCES `study_extra_details` (`id`) ON DELETE CASCADE
);
