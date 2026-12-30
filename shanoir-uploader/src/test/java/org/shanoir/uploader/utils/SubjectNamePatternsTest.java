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

package org.shanoir.uploader.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.shanoir.uploader.model.rest.Center;
import org.shanoir.uploader.model.rest.Study;
import org.shanoir.uploader.model.rest.StudyCenter;
import org.shanoir.uploader.model.rest.SubjectNameConfig;

class SubjectNamePatternsTest {

    private static final Long RENNES = 1L;
    private static final Long PARIS = 2L;
    private static final Long CLINIC = 3L;

    private Study study;

    @BeforeEach
    void setup() {
        SubjectNameConfig config = new SubjectNameConfig();
        config.setPrefixType("CUSTOM");
        config.setCustomPrefixes(new ArrayList<>(List.of("STUDY")));
        config.setSeparator("_");
        config.setIdLength(3);
        config.setIdType("NUMERIC");
        config.setUseCenterPrefix(true);
        study = new Study();
        study.setName("Study");
        study.setSubjectNameConfig(config);
        // an imaging center only used for acquisitions, without index
        study.setStudyCenterList(new ArrayList<>(List.of(studyCenter(RENNES, "REN"), studyCenter(PARIS, "PAR"), studyCenter(CLINIC, null))));
        // same regex as the server builds
        study.setSubjectNamePattern("^STUDY_(REN|PAR)_[0-9]{3}$");
    }

    @Test
    void regexIsTheOneOfTheServer() {
        assertEquals(study.getSubjectNamePattern(), SubjectNamePatterns.toRegex(study, List.of("REN", "PAR")));
    }

    @Test
    void validNameOfACenterTheUserHasRightsOn() {
        assertNull(SubjectNamePatterns.checkName(study, "STUDY_REN_001", List.of(RENNES, CLINIC)));
        // rights unknown: only the pattern is checked
        assertNull(SubjectNamePatterns.checkName(study, "STUDY_PAR_001", null));
    }

    @Test
    void restrictedUserMustUseTheIndexOfOneOfHisCenters() {
        String error = SubjectNamePatterns.checkName(study, "STUDY_PAR_001", List.of(RENNES, CLINIC));
        assertTrue(error.contains("centers you have rights on") && error.contains("REN"), error);

        error = SubjectNamePatterns.checkName(study, "STUDY_REN_001", List.of(CLINIC));
        assertTrue(error.contains("None of the centers you have rights on"), error);
    }

    @Test
    void unknownCenterIndexHasItsOwnMessage() {
        String error = SubjectNamePatterns.checkName(study, "STUDY_99_001", List.of(RENNES));
        assertTrue(error.contains("\"99\"") && error.contains("REN, PAR"), error);
    }

    @Test
    void otherMistakesGetTheGenericMessageWithExamples() {
        String error = SubjectNamePatterns.checkName(study, "STUDY_001", List.of(RENNES));
        assertTrue(error.contains("does not match") && error.contains("STUDY_REN_001"), error);
    }

    @Test
    void withoutConfigurationOnlyTheRegexIsChecked() {
        // server older than the configuration
        study.setSubjectNameConfig(null);
        assertNull(SubjectNamePatterns.checkName(study, "STUDY_PAR_001", List.of(RENNES)));
        assertTrue(SubjectNamePatterns.checkName(study, "STUDY_99_001", List.of(RENNES)).contains("does not match"));
    }

    @Test
    void noPatternAcceptsAnyName() {
        study.setSubjectNamePattern(null);
        assertNull(SubjectNamePatterns.checkName(study, "anything", List.of()));
    }

    @Test
    void specialCharactersAreEscapedLikeTheServer() {
        assertEquals("A\\.B\\(C\\)", SubjectNamePatterns.escape("A.B(C)"));
    }

    private static StudyCenter studyCenter(Long centerId, String index) {
        StudyCenter studyCenter = new StudyCenter();
        studyCenter.setCenter(new Center(centerId, "center " + centerId));
        studyCenter.setSubjectNamePrefix(index);
        return studyCenter;
    }
}
