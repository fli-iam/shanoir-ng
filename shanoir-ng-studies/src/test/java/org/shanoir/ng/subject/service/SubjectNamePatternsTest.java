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

package org.shanoir.ng.subject.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.shanoir.ng.center.model.Center;
import org.shanoir.ng.shared.error.FieldErrorMap;
import org.shanoir.ng.study.model.Study;
import org.shanoir.ng.study.model.SubjectNameConfig;
import org.shanoir.ng.study.model.SubjectNameConfig.IdType;
import org.shanoir.ng.study.model.SubjectNameConfig.PrefixType;
import org.shanoir.ng.studycenter.StudyCenter;

class SubjectNamePatternsTest {

    private Study study;

    @BeforeEach
    void setup() {
        study = new Study();
        study.setName("STUDY");
        study.setStudyCenterList(new ArrayList<>());
    }

    @Test
    void noConfigMeansNoPattern() {
        assertNull(SubjectNamePatterns.toRegex(study));
        study.setExtraDetails(SubjectNameConfigs.extraDetails(new SubjectNameConfig()));
        assertNull(SubjectNamePatterns.toRegex(study));
    }

    @Test
    void studyNamePrefixFollowsTheStudyName() {
        SubjectNameConfig config = SubjectNameConfigs.custom("UNUSED", "-", 4);
        config.setPrefixType(PrefixType.STUDY_NAME);
        config.setIdType(IdType.ALPHANUMERIC);
        study.setExtraDetails(SubjectNameConfigs.extraDetails(config));
        assertEquals("^STUDY-[A-Za-z0-9]{4}$", SubjectNamePatterns.toRegex(study));

        // review point 4: renaming the study changes the pattern
        study.setName("RENAMED");
        assertEquals("^RENAMED-[A-Za-z0-9]{4}$", SubjectNamePatterns.toRegex(study));
    }

    @Test
    void severalCustomPrefixesAndSpecialCharactersAreEscaped() {
        SubjectNameConfig config = SubjectNameConfigs.custom("A.B", ".", 3);
        config.getCustomPrefixes().add("C(D)");
        config.getCustomPrefixes().add(" ");
        study.setExtraDetails(SubjectNameConfigs.extraDetails(config));

        String regex = SubjectNamePatterns.toRegex(study);

        assertEquals("^(A\\.B|C\\(D\\))\\.[0-9]{3}$", regex);
        assertTrue("C(D).042".matches(regex));
        assertTrue(!"AxB.042".matches(regex));
    }

    @Test
    void centerSegmentFollowsTheCurrentCenters() {
        study.setExtraDetails(SubjectNameConfigs.extraDetails(SubjectNameConfigs.customWithCenter("STUDY", "_", 3)));
        // no center index yet: no name can match
        String noIndexRegex = SubjectNamePatterns.toRegex(study);
        assertFalse("STUDY_001".matches(noIndexRegex));
        assertFalse("STUDY__001".matches(noIndexRegex));

        study.getStudyCenterList().add(studyCenter(1L, "01"));
        study.getStudyCenterList().add(studyCenter(2L, "02"));
        assertEquals("^STUDY_(01|02)_[0-9]{3}$", SubjectNamePatterns.toRegex(study));

        // a center added without index doesn't make the center index optional
        study.getStudyCenterList().add(studyCenter(3L, null));
        String regex = SubjectNamePatterns.toRegex(study);
        assertEquals("^STUDY_(01|02)_[0-9]{3}$", regex);
        assertFalse("STUDY_001".matches(regex));
        assertTrue("STUDY_02_001".matches(regex));
    }

    @Test
    void centerPrefixIsIgnoredWhenNotUsed() {
        study.setExtraDetails(SubjectNameConfigs.extraDetails(SubjectNameConfigs.custom("STUDY", "_", 3)));
        study.getStudyCenterList().add(studyCenter(1L, "01"));

        assertEquals("^STUDY_[0-9]{3}$", SubjectNamePatterns.toRegex(study));
        assertEquals("STUDY_", SubjectNamePatterns.nameBase(study, "01").base());
    }

    @Test
    void nameBaseUsesTheFirstPrefixAndTheCenterPrefix() {
        SubjectNameConfig config = SubjectNameConfigs.customWithCenter("FIRST", "-", 4);
        config.getCustomPrefixes().add("SECOND");
        study.setExtraDetails(SubjectNameConfigs.extraDetails(config));
        study.getStudyCenterList().add(studyCenter(1L, "01"));

        SubjectNamePatterns.NameBase nameBase = SubjectNamePatterns.nameBase(study, "01");

        assertEquals("FIRST-01-", nameBase.base());
        assertEquals(4, nameBase.idLength());
    }

    @Test
    void nameBaseIsNullWhenAMandatoryCenterPrefixIsMissing() {
        study.setExtraDetails(SubjectNameConfigs.extraDetails(SubjectNameConfigs.customWithCenter("STUDY", "_", 3)));
        study.getStudyCenterList().add(studyCenter(1L, "01"));

        assertNull(SubjectNamePatterns.nameBase(study, null));
        assertNull(SubjectNamePatterns.nameBase(study, "99"));

        // a center without index in the study doesn't make it optional
        study.getStudyCenterList().add(studyCenter(2L, null));
        assertNull(SubjectNamePatterns.nameBase(study, null));
    }

    @Test
    void validateRejectsAnIncompleteConfig() {
        SubjectNameConfig config = new SubjectNameConfig();
        config.setPrefixType(PrefixType.CUSTOM);
        config.setCustomPrefixes(List.of(" "));
        config.setSeparator("");
        config.setIdLength(0);

        FieldErrorMap errors = SubjectNamePatterns.validate(config);

        assertEquals(4, errors.get(SubjectNamePatterns.CONFIG_FIELD).size());
        study.setExtraDetails(SubjectNameConfigs.extraDetails(config));
        assertNull(SubjectNamePatterns.toRegex(study));
    }

    @Test
    void validateAcceptsADisabledOrCompleteConfig() {
        assertTrue(SubjectNamePatterns.validate((SubjectNameConfig) null).isEmpty());
        assertTrue(SubjectNamePatterns.validate(new SubjectNameConfig()).isEmpty());
        assertTrue(SubjectNamePatterns.validate(SubjectNameConfigs.custom("STUDY", "_", 3)).isEmpty());
    }

    @Test
    void validateRequiresAtLeastOneCenterIndexWhenTheCenterIndexIsUsed() {
        study.setExtraDetails(SubjectNameConfigs.extraDetails(SubjectNameConfigs.customWithCenter("STUDY", "_", 3)));
        study.getStudyCenterList().add(studyCenter(1L, null));
        FieldErrorMap errors = SubjectNamePatterns.validate(study);
        assertEquals("centerIndexRequired", errors.get(SubjectNamePatterns.CONFIG_FIELD).get(0).getCode());

        // centers only used for acquisitions can stay without index
        study.getStudyCenterList().add(studyCenter(2L, "01"));
        assertTrue(SubjectNamePatterns.validate(study).isEmpty());

        // not required when the center index is not used
        study.getStudyCenterList().remove(1);
        study.getExtraDetails().getSubjectNameConfig().setUseCenterPrefix(false);
        assertTrue(SubjectNamePatterns.validate(study).isEmpty());
    }

    @Test
    void unknownCenterIndexIsFoundInANameOtherwiseRight() {
        SubjectNameConfig config = SubjectNameConfigs.customWithCenter("STUDY", "_", 3);
        study.setExtraDetails(SubjectNameConfigs.extraDetails(config));
        study.getStudyCenterList().add(studyCenter(1L, "01"));

        assertEquals("99", SubjectNamePatterns.unknownCenterIndex(study, "STUDY_99_001"));
        // existing index, wrong prefix, wrong identifier or no index: not an unknown index
        assertNull(SubjectNamePatterns.unknownCenterIndex(study, "STUDY_01_001"));
        assertNull(SubjectNamePatterns.unknownCenterIndex(study, "OTHER_99_001"));
        assertNull(SubjectNamePatterns.unknownCenterIndex(study, "STUDY_99_0001"));
        assertNull(SubjectNamePatterns.unknownCenterIndex(study, "STUDY_001"));

        config.setUseCenterPrefix(false);
        assertNull(SubjectNamePatterns.unknownCenterIndex(study, "STUDY_99_001"));
    }

    @Test
    void regexWithSomeCenterIndexesOnly() {
        study.setExtraDetails(SubjectNameConfigs.extraDetails(SubjectNameConfigs.customWithCenter("STUDY", "_", 3)));
        study.getStudyCenterList().add(studyCenter(1L, "01"));
        study.getStudyCenterList().add(studyCenter(2L, "02"));

        assertEquals("^STUDY_(02)_[0-9]{3}$", SubjectNamePatterns.toRegex(study, List.of("02")));
        assertFalse("STUDY_01_001".matches(SubjectNamePatterns.toRegex(study, List.of())));
    }

    private static StudyCenter studyCenter(Long centerId, String subjectNamePrefix) {
        Center center = new Center();
        center.setId(centerId);
        StudyCenter studyCenter = new StudyCenter();
        studyCenter.setCenter(center);
        studyCenter.setSubjectNamePrefix(subjectNamePrefix);
        return studyCenter;
    }
}
