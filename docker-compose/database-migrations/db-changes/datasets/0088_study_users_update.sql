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

-- Rebuilds the datasets copy of the study members from studies, the master copy.
-- Study-user updates sent by ms studies were not applied by ms datasets after its
-- jackson3 migration: new, changed and removed members, rights, centers and
-- expiration dates were left out of date.

START TRANSACTION;

DELETE FROM datasets.study_user_center;
DELETE FROM datasets.study_user_study_user_rights;
DELETE FROM datasets.study_user;

INSERT INTO datasets.study_user
       (id, receive_study_user_report, receive_new_import_report, study_id, user_id, user_name, confirmed,
        expiration_date, received_expiration_notification)
SELECT id, receive_study_user_report, receive_new_import_report, study_id, user_id, user_name, confirmed,
       expiration_date, received_expiration_notification
FROM studies.study_user;

INSERT INTO datasets.study_user_study_user_rights (study_user_id, study_user_rights)
SELECT study_user_id, study_user_rights
FROM studies.study_user_study_user_rights;

INSERT INTO datasets.study_user_center (study_user_id, center_id)
SELECT study_user_id, center_id
FROM studies.study_user_center;

COMMIT;
