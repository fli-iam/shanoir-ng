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

import java.util.ArrayList;
import java.util.List;

import org.shanoir.ng.study.model.StudyExtraDetails;
import org.shanoir.ng.study.model.SubjectNameConfig;
import org.shanoir.ng.study.model.SubjectNameConfig.IdType;
import org.shanoir.ng.study.model.SubjectNameConfig.PrefixType;

/**
 * Subject name configurations for the tests.
 */
public final class SubjectNameConfigs {

    private SubjectNameConfigs() { }

    /** Names like "PREFIX" + separator + idLength digits, e.g. custom("STUDY", "_", 3) gives STUDY_001. */
    public static SubjectNameConfig custom(String prefix, String separator, int idLength) {
        SubjectNameConfig config = new SubjectNameConfig();
        config.setPrefixType(PrefixType.CUSTOM);
        config.setCustomPrefixes(new ArrayList<>(List.of(prefix)));
        config.setSeparator(separator);
        config.setIdLength(idLength);
        config.setIdType(IdType.NUMERIC);
        config.setUseCenterPrefix(false);
        return config;
    }

    /** Same as custom(), with the center prefix between the prefix and the identifier. */
    public static SubjectNameConfig customWithCenter(String prefix, String separator, int idLength) {
        SubjectNameConfig config = custom(prefix, separator, idLength);
        config.setUseCenterPrefix(true);
        return config;
    }

    public static StudyExtraDetails extraDetails(SubjectNameConfig config) {
        StudyExtraDetails extraDetails = new StudyExtraDetails();
        extraDetails.setSubjectNameConfig(config);
        return extraDetails;
    }
}
