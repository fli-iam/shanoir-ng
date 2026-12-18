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

package org.shanoir.ng.study.model;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;

/**
 * Configuration of the common name that the new subjects of a study must have:
 * PREFIX[SEPARATOR CENTER_PREFIX]SEPARATOR IDENTIFIER, e.g. "STUDY-01-0042".
 *
 * Only the configuration is stored: the regex is built when needed from the current
 * study name and center prefixes (see SubjectNamePatterns), so that it stays right
 * when the study is renamed or when centers are added.
 */
@Embeddable
public class SubjectNameConfig {

    /** Where the PREFIX part of the name comes from. */
    public enum PrefixType {
        /** The study name. */
        STUDY_NAME,
        /** One of the customPrefixes. */
        CUSTOM
    }

    /** Characters allowed in the IDENTIFIER part of the name. */
    public enum IdType {
        /** Digits only. */
        NUMERIC,
        /** Letters and digits. */
        ALPHANUMERIC
    }

    /** Null when the study has no subject name pattern. */
    @Enumerated(EnumType.STRING)
    @Column(name = "subject_name_prefix_type")
    private PrefixType prefixType;

    @ElementCollection
    @CollectionTable(name = "study_extra_details_subject_name_prefix",
            joinColumns = @JoinColumn(name = "study_extra_details_id"))
    @OrderColumn(name = "prefix_order")
    @Column(name = "prefix")
    private List<String> customPrefixes = new ArrayList<>();

    @Column(name = "subject_name_separator")
    private String separator;

    @Column(name = "subject_name_id_length")
    private Integer idLength;

    @Enumerated(EnumType.STRING)
    @Column(name = "subject_name_id_type")
    private IdType idType;

    /** Inserts the center prefix (StudyCenter.subjectNamePrefix) of the subject's center in the name. */
    @Column(name = "subject_name_use_center_prefix")
    private Boolean useCenterPrefix;

    /**
     * @return a copy not attached to the persistence context, e.g. to serialize it outside a transaction
     */
    public SubjectNameConfig copy() {
        SubjectNameConfig copy = new SubjectNameConfig();
        copy.setPrefixType(prefixType);
        copy.setCustomPrefixes(customPrefixes == null ? new ArrayList<>() : new ArrayList<>(customPrefixes));
        copy.setSeparator(separator);
        copy.setIdLength(idLength);
        copy.setIdType(idType);
        copy.setUseCenterPrefix(useCenterPrefix);
        return copy;
    }

    public PrefixType getPrefixType() {
        return prefixType;
    }

    public void setPrefixType(PrefixType prefixType) {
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

    public IdType getIdType() {
        return idType;
    }

    public void setIdType(IdType idType) {
        this.idType = idType;
    }

    public Boolean getUseCenterPrefix() {
        return useCenterPrefix;
    }

    public void setUseCenterPrefix(Boolean useCenterPrefix) {
        this.useCenterPrefix = useCenterPrefix;
    }

}
