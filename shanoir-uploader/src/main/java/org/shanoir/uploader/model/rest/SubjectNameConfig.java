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

package org.shanoir.uploader.model.rest;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration of the common name of the new subjects of a study, as sent by the studies
 * microservice (StudyDTO / IdNameCenterStudyDTO): PREFIX[SEPARATOR CENTER_INDEX]SEPARATOR IDENTIFIER,
 * e.g. "STUDY-01-0042". Null on the study when it has no subject name pattern.
 */
public class SubjectNameConfig {

    /** STUDY_NAME or CUSTOM, null when the study has no subject name pattern. */
    private String prefixType;

    private List<String> customPrefixes = new ArrayList<>();

    private String separator;

    private Integer idLength;

    /** NUMERIC or ALPHANUMERIC. */
    private String idType;

    /** The name contains the index of a center of the study (StudyCenter.subjectNamePrefix). */
    private Boolean useCenterPrefix;

    public String getPrefixType() {
        return prefixType;
    }

    public void setPrefixType(String prefixType) {
        this.prefixType = prefixType;
    }

    public List<String> getCustomPrefixes() {
        return customPrefixes;
    }

    public void setCustomPrefixes(List<String> customPrefixes) {
        this.customPrefixes = customPrefixes;
    }

    public String getSeparator() {
        return separator;
    }

    public void setSeparator(String separator) {
        this.separator = separator;
    }

    public Integer getIdLength() {
        return idLength;
    }

    public void setIdLength(Integer idLength) {
        this.idLength = idLength;
    }

    public String getIdType() {
        return idType;
    }

    public void setIdType(String idType) {
        this.idType = idType;
    }

    public Boolean getUseCenterPrefix() {
        return useCenterPrefix;
    }

    public void setUseCenterPrefix(Boolean useCenterPrefix) {
        this.useCenterPrefix = useCenterPrefix;
    }

}
