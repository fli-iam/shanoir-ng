package org.shanoir.uploader.model.rest;

import java.util.Date;
import java.util.List;

import org.shanoir.uploader.ShUpConfig;

import com.fasterxml.jackson.annotation.JsonFormat;
/**
 * Light implementation of Study object from ms studies.
 * ShUp has no dependency to ms studies, what is wanted
 * so far, to keep the coupling more loose. ShUp is a tool
 * for imports: dependencies to ms import and ms datasets.
 */
public class Study implements Comparable<Study> {

    private Long id;

    private String name;

    private String studyStatus;

    private List<StudyCard> studyCards;

    private List<StudyCenter> studyCenterList;

    private Boolean compatible;

    private Boolean isDraft;

    private String studyCardPolicy;

    /**
     * Ids of the centers the connected user is restricted to on this study.
     * Null or empty means the user has no center restriction.
     */
    private List<Long> restrictedCenterIds;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd", timezone = "Europe/Paris")
    private Date startDate;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd", timezone = "Europe/Paris")
    private Date endDate;

    private StudyExtraDetails extraDetails;

    private Profile profile;

    /** Regex built by the server from subjectNameConfig, null when the study has no subject name pattern. */
    private String subjectNamePattern;

    private SubjectNameConfig subjectNameConfig;

    public SubjectNameConfig getSubjectNameConfig() {
        return subjectNameConfig;
    }

    public void setSubjectNameConfig(SubjectNameConfig subjectNameConfig) {
        this.subjectNameConfig = subjectNameConfig;
    }

    public StudyExtraDetails getExtraDetails() {
        return extraDetails;
    }

    public void setExtraDetails(StudyExtraDetails extraDetails) {
        this.extraDetails = extraDetails;
    }

    public String getSubjectNamePattern() {
        return subjectNamePattern;
    }

    public void setSubjectNamePattern(String subjectNamePattern) {
        this.subjectNamePattern = subjectNamePattern;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getStudyStatus() {
        return studyStatus;
    }

    public void setStudyStatus(String studyStatus) {
        this.studyStatus = studyStatus;
    }

    public List<StudyCard> getStudyCards() {
        return studyCards;
    }

    public void setStudyCards(List<StudyCard> studyCards) {
        this.studyCards = studyCards;
    }

    public List<StudyCenter> getStudyCenterList() {
        return studyCenterList;
    }

    public void setStudyCenterList(List<StudyCenter> studyCenterList) {
        this.studyCenterList = studyCenterList;
    }

    public Boolean getCompatible() {
        return compatible;
    }

    public void setCompatible(Boolean compatible) {
        this.compatible = compatible;
    }

    public String getStudyCardPolicy() {
        return studyCardPolicy;
    }

    public void setStudyCardPolicy(String studyCardPolicy) {
        this.studyCardPolicy = studyCardPolicy;
    }

    public List<Long> getRestrictedCenterIds() {
        return restrictedCenterIds;
    }

    public void setRestrictedCenterIds(List<Long> restrictedCenterIds) {
        this.restrictedCenterIds = restrictedCenterIds;
    }

    public String toString() {
        if (this.getStudyCards() != null && !this.getStudyCards().isEmpty()) {
            if (compatible) {
                return ShUpConfig.resourceBundle.getString("shanoir.uploader.import.compatible") + " " + this.getName();
            } else {
                return this.getName();
            }
        } else {
            return this.getName() + ", 0 study card.";
        }
    }

    public int compareTo(Study o) {
        return Long.compare(this.getId(), o.getId());
    }

    public boolean isWithStudyCards() {
        if (studyCardPolicy != null) {
            if (studyCardPolicy.equals(StudyCardPolicy.MANDATORY.getIdString())) {
                return true;
            } else if (studyCardPolicy.equals(StudyCardPolicy.DISABLED.getIdString())) {
                return false;
            }
        }
        return false;
    }

    public Boolean getIsDraft() {
        return isDraft;
    }

    public void setIsDraft(Boolean isDraft) {
        this.isDraft = isDraft;
    }

    public Date getStartDate() {
        return startDate;
    }

    public void setStartDate(Date startDate) {
        this.startDate = startDate;
    }

    public Date getEndDate() {
        return endDate;
    }

    public void setEndDate(Date endDate) {
        this.endDate = endDate;
    }

    public Profile getProfile() {
        return profile;
    }

    public void setProfile(Profile profile) {
        this.profile = profile;
    }

}
