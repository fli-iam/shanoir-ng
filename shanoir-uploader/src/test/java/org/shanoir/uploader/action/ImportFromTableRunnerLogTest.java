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

package org.shanoir.uploader.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.shanoir.ng.importer.dicom.query.DicomQuery;
import org.shanoir.ng.utils.Utils;

public class ImportFromTableRunnerLogTest {

    @Test
    void patientIdentifiersAreHashed() {
        DicomQuery query = new DicomQuery();
        query.setPatientName("DOE^JOHN");
        query.setPatientID("*0012345");
        query.setPatientBirthDate("19800131");
        query.setStudyDate("20220701-20220708");
        query.setModality("XA");

        String log = ImportFromTableRunner.dicomQueryForLog(query);

        assertFalse(log.contains("DOE"), log);
        assertFalse(log.contains("12345"), log);
        assertFalse(log.contains("19800131"), log);
        // Hashed as in the other logs, to follow a same patient along the import
        assertTrue(log.contains("patientID=" + Utils.sha256("*0012345")), log);
        assertTrue(log.contains("patientName=" + Utils.sha256("DOE^JOHN")), log);
        assertTrue(log.contains("patientBirthDate=" + Utils.sha256("19800131")), log);
        // Non identifying criteria stay readable, to debug the PACS queries
        assertTrue(log.contains("studyDate=20220701-20220708"), log);
        assertTrue(log.contains("modality=XA"), log);
    }

    @Test
    void emptyIdentifiersAreReportedAsEmpty() {
        DicomQuery query = new DicomQuery();
        query.setPatientID(" ");

        String log = ImportFromTableRunner.dicomQueryForLog(query);

        assertTrue(log.contains("patientID=<empty>"), log);
        assertTrue(log.contains("patientName=<empty>"), log);
        assertEquals("null", ImportFromTableRunner.dicomQueryForLog(null));
    }

}
