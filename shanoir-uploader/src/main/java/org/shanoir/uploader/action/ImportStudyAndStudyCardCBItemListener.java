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

import java.awt.Color;
import java.awt.event.ItemEvent;
import java.awt.event.ItemListener;
import java.text.ParseException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

import org.shanoir.ng.shared.dicom.EquipmentDicom;
import org.shanoir.ng.shared.dicom.InstitutionDicom;
import org.shanoir.uploader.ShUpConfig;
import org.shanoir.uploader.gui.ImportDialog;
import org.shanoir.uploader.gui.MainWindow;
import org.shanoir.uploader.gui.customcomponent.JComboBoxMandatory;
import org.shanoir.uploader.model.rest.AcquisitionEquipment;
import org.shanoir.uploader.model.rest.Examination;
import org.shanoir.uploader.model.rest.HemisphericDominance;
import org.shanoir.uploader.model.rest.IdName;
import org.shanoir.uploader.model.rest.ImagedObjectCategory;
import org.shanoir.uploader.model.rest.Study;
import org.shanoir.uploader.model.rest.StudyCard;
import org.shanoir.uploader.model.rest.Subject;
import org.shanoir.uploader.model.rest.SubjectType;
import org.shanoir.uploader.service.rest.ShanoirUploaderServiceClient;
import org.shanoir.uploader.utils.SubjectNamePatterns;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ImportStudyAndStudyCardCBItemListener implements ItemListener {

    private static final Logger LOG = LoggerFactory.getLogger(ImportStudyAndStudyCardCBItemListener.class);

    private MainWindow mainWindow;

    private InstitutionDicom institutionDicom;

    private EquipmentDicom equipmentDicom;

    private String subjectIdentifier;

    private List<Examination> examinationsOfSubject;

    private Date studyDate;

    private ImportStudyCardFilterDocumentListener importStudyCardDocumentListener;

    private ShanoirUploaderServiceClient serviceClient;

    public ImportStudyAndStudyCardCBItemListener(MainWindow mainWindow, InstitutionDicom institutionDicom, EquipmentDicom equipmentDicom, String subjectIdentifier, Date studyDate, ImportStudyCardFilterDocumentListener importStudyCardDocumentListener, ShanoirUploaderServiceClient serviceClient) {
        this.mainWindow = mainWindow;
        this.institutionDicom = institutionDicom;
        this.equipmentDicom = equipmentDicom;
        this.subjectIdentifier = subjectIdentifier;
        this.studyDate = studyDate;
        this.importStudyCardDocumentListener = importStudyCardDocumentListener;
        this.serviceClient = serviceClient;
    }

    public void itemStateChanged(ItemEvent e) {
        Subject subject = null;
        int state = e.getStateChange();
        if (state == ItemEvent.SELECTED) {
            if (e.getSource().equals(mainWindow.importDialog.studyCB)) {
                Study study = (Study) e.getItem();
                if (study.isWithStudyCards()) {
                    updateStudyCards(study);
                    showOrHideStudyCardComponents(true);
                } else { // if no study card, we generate the center from the info DICOM
                    mainWindow.importDialog.mrExaminationCenterCB.removeAllItems();
                    IdName centerIdName = new IdName(0L, "Automatic, as above");
                    mainWindow.importDialog.mrExaminationCenterCB.addItem(centerIdName);
                    showOrHideStudyCardComponents(false);
                }
                // Profile OFSEP: search in study with subject identifier
                if (ShUpConfig.isModeSubjectNameAutoIncrement()) {
                    subject = getSubject(study.getId(), subjectIdentifier);
                    mainWindow.importDialog.existingSubjectsCB.removeAllItems();
                    mainWindow.importDialog.existingSubjectsCB.addItem(subject);
                // Profile Neurinfo: user has free selection of subject
                } else if (ShUpConfig.isModeSubjectNameManual()) {
                    updateExistingSubjects(study);
                    subject = (Subject) mainWindow.importDialog.existingSubjectsCB.getSelectedItem();
                    updateSubjectNameToolTip(study);
                }
                updateImportDialogForSubject(subject, mainWindow.importDialog, mainWindow.resourceBundle);
                examinationsOfSubject = updateExaminations(subject);
                filterExistingExamsForSelectedStudy(study);
            }
            // the selection of the StudyCard and its center defines
            // the center for new created examinations
            if (e.getSource().equals(mainWindow.importDialog.studyCardCB)) {
                JComboBoxMandatory comboBox = (JComboBoxMandatory) e.getSource();
                StudyCard studyCard = (StudyCard) comboBox.getSelectedItem();
                // put center into exam using study card and acquisition equipment
                mainWindow.importDialog.mrExaminationCenterCB.removeAllItems();
                AcquisitionEquipment equipment = studyCard.getAcquisitionEquipment();
                if (equipment != null) {
                    IdName center = equipment.getCenter();
                    mainWindow.importDialog.mrExaminationCenterCB.addItem(center);
                }
            }
            // the selection of an existing subject defines the list of existing exams
            if (e.getSource().equals(mainWindow.importDialog.existingSubjectsCB)) {
                Study study = (Study) mainWindow.importDialog.studyCB.getSelectedItem();
                subject = (Subject) mainWindow.importDialog.existingSubjectsCB.getSelectedItem();
                updateImportDialogForSubject(subject, mainWindow.importDialog, mainWindow.resourceBundle);
                examinationsOfSubject = updateExaminations(subject);
                filterExistingExamsForSelectedStudy(study);
            }
        } // ignore otherwise
    }

    /**
     * Shows the format of the common name required by the study's subject name pattern on the subject
     * name field. The field is not prefilled: a name in it means that a new subject is created, instead
     * of an existing one selected.
     */
    private void updateSubjectNameToolTip(Study study) {
        List<String> examples = SubjectNamePatterns.examples(study, SubjectNamePatterns.centerIndexes(study.getStudyCenterList()));
        mainWindow.importDialog.subjectTextField.setToolTipText(examples.isEmpty() ? null
                : "Common name of a new subject, required by this study: e.g. " + String.join(", ", examples));
    }

    private Subject getSubject(final Long studyId, final String subjectIdentifier) {
        if (studyId != null && subjectIdentifier != null) {
            try {
                return serviceClient.findSubjectByStudyIdAndSubjectIdentifier(studyId, subjectIdentifier);
            } catch (Exception e) {
                LOG.error(e.getMessage(), e);
            }
        }
        return null;
    }

    private void showOrHideStudyCardComponents(boolean show) {
        mainWindow.importDialog.studyCardLabel.setVisible(show);
        mainWindow.importDialog.studyCardCB.setVisible(show);
        mainWindow.importDialog.studyCardFilterLabel.setVisible(show);
        mainWindow.importDialog.studyCardFilterTextField.setVisible(show);
        mainWindow.importDialog.mriCenterText.setEditable(!show);
        mainWindow.importDialog.mriCenterAddressText.setEditable(!show);
        mainWindow.importDialog.mriManufacturerText.setEditable(!show);
        mainWindow.importDialog.mriManufacturersModelNameText.setEditable(!show);
        mainWindow.importDialog.mriMagneticFieldStrengthText.setEditable(!show);
        mainWindow.importDialog.mriDeviceSerialNumberText.setEditable(!show);
        if (show) {
            mainWindow.importDialog.mriCenterText.setBackground(Color.LIGHT_GRAY);
            mainWindow.importDialog.mriCenterAddressText.setBackground(Color.LIGHT_GRAY);
            mainWindow.importDialog.mriManufacturerText.setBackground(Color.LIGHT_GRAY);
            mainWindow.importDialog.mriManufacturersModelNameText.setBackground(Color.LIGHT_GRAY);
            mainWindow.importDialog.mriMagneticFieldStrengthText.setBackground(Color.LIGHT_GRAY);
            mainWindow.importDialog.mriDeviceSerialNumberText.setBackground(Color.LIGHT_GRAY);
        } else {
            mainWindow.importDialog.mriCenterText.setBackground(Color.WHITE);
            mainWindow.importDialog.mriCenterAddressText.setBackground(Color.WHITE);
            mainWindow.importDialog.mriManufacturerText.setBackground(Color.WHITE);
            mainWindow.importDialog.mriManufacturersModelNameText.setBackground(Color.WHITE);
            mainWindow.importDialog.mriMagneticFieldStrengthText.setBackground(Color.WHITE);
            mainWindow.importDialog.mriDeviceSerialNumberText.setBackground(Color.WHITE);
        }
        updateImportDialogForMRICenter(this.institutionDicom, this.equipmentDicom);
    }

    private void updateImportDialogForMRICenter(InstitutionDicom institutionDicom, EquipmentDicom equipmentDicom) {
        if (institutionDicom == null) {
            LOG.error("updateImportDialogForMRICenter: no institution found.");
        } else {
            mainWindow.importDialog.mriCenterText.setText(institutionDicom.getInstitutionName());
            mainWindow.importDialog.mriCenterAddressText.setText(institutionDicom.getInstitutionAddress());
        }
        if (equipmentDicom == null) {
            LOG.error("updateImportDialogForMRICenter: no equipment found.");
        } else {
            mainWindow.importDialog.mriStationNameText.setText(equipmentDicom.getStationName());
            mainWindow.importDialog.mriManufacturerText.setText(equipmentDicom.getManufacturer());
            mainWindow.importDialog.mriManufacturersModelNameText.setText(equipmentDicom.getManufacturerModelName());
            mainWindow.importDialog.mriMagneticFieldStrengthText.setText(equipmentDicom.getMagneticFieldStrength());
            mainWindow.importDialog.mriDeviceSerialNumberText.setText(equipmentDicom.getDeviceSerialNumber());
        }
    }

    public static void updateImportDialogForSubject(Subject subject, ImportDialog importDialog, ResourceBundle resourceBundle) {
        // Profile OFSEP: create new or use existing, but no modification
        if (ShUpConfig.isModeSubjectNameAutoIncrement()) {
            // Subject found in study via identifier: fix it
            if (subject != null) {
                importDialog.subjectTextField.setText("");
                importDialog.existingSubjectsCB.setEnabled(true);
                importDialog.existingSubjectsCB.setEditable(false);
                importDialog.existingSubjectsCB.setVisible(true);
                importDialog.existingSubjectsCB.setBackground(Color.WHITE);
            } else {
                importDialog.subjectTextField
                        .setText(resourceBundle.getString("shanoir.uploader.import.subject.autofill"));
                importDialog.existingSubjectsCB.setEnabled(false);
                importDialog.existingSubjectsCB.setEditable(false);
                importDialog.existingSubjectsCB.setVisible(false);
                importDialog.existingSubjectsCB.setBackground(Color.LIGHT_GRAY);
            }
            importDialog.subjectTextField.setBackground(Color.LIGHT_GRAY);
            importDialog.subjectTextField.setEnabled(false);
            importDialog.subjectTextField.setEditable(false);
            importDialog.subjectTextField.setValueSet(true);
        // Profile Neurinfo: enable manual edition
        } else if (ShUpConfig.isModeSubjectNameManual()) {
            importDialog.subjectTextField.setEnabled(true);
            importDialog.subjectTextField.setEditable(true);
            importDialog.subjectTextField.setBackground(Color.WHITE);
            if (subject != null) {
                importDialog.existingSubjectsCB.setEnabled(true);
                importDialog.existingSubjectsCB.setEditable(true);
                importDialog.existingSubjectsCB.setVisible(true);
                importDialog.existingSubjectsCB.setBackground(Color.WHITE);
            }
        }
        if (subject != null) {
            fixSubjectValuesInDialog(subject, importDialog);
        } else {
            clearSubjectValuesInDialog(importDialog);
        }
    }

    private static void clearSubjectValuesInDialog(ImportDialog importDialog) {
        /**
         * Insert subject specific items into combo boxes from model classes.
         * Should be there nevertheless if subject exists or not.
         */
        // Insert ImageObjectCategory objects
        importDialog.subjectImageObjectCategoryCB.setEnabled(true);
        importDialog.subjectImageObjectCategoryCB.setBackground(Color.WHITE);
        importDialog.subjectImageObjectCategoryCB.removeAllItems();
        for (int i = 0; i < ImagedObjectCategory.values().length; i++) {
            importDialog.subjectImageObjectCategoryCB.addItem(ImagedObjectCategory.values()[i]);
        }
        importDialog.subjectImageObjectCategoryCB.setSelectedItem(ImagedObjectCategory.values()[1]);
        // Insert String here, as the model does not contain "", the unknown, not selected hemdom
        importDialog.subjectLanguageHemisphericDominanceCB.setEnabled(true);
        importDialog.subjectLanguageHemisphericDominanceCB.setBackground(Color.WHITE);
        importDialog.subjectLanguageHemisphericDominanceCB.removeAllItems();
        importDialog.subjectLanguageHemisphericDominanceCB.addItem("");
        importDialog.subjectLanguageHemisphericDominanceCB.addItem(HemisphericDominance.Left.getName());
        importDialog.subjectLanguageHemisphericDominanceCB.addItem(HemisphericDominance.Right.getName());
        importDialog.subjectManualHemisphericDominanceCB.setEnabled(true);
        importDialog.subjectManualHemisphericDominanceCB.setBackground(Color.WHITE);
        importDialog.subjectManualHemisphericDominanceCB.removeAllItems();
        importDialog.subjectManualHemisphericDominanceCB.addItem("");
        importDialog.subjectManualHemisphericDominanceCB.addItem(HemisphericDominance.Left.getName());
        importDialog.subjectManualHemisphericDominanceCB.addItem(HemisphericDominance.Right.getName());
        importDialog.subjectIsPhysicallyInvolvedCB.setEnabled(true);
        importDialog.subjectIsPhysicallyInvolvedCB.setBackground(Color.WHITE);
        importDialog.subjectIsPhysicallyInvolvedCB.setSelected(true);
        importDialog.subjectTypeCB.setEnabled(true);
        importDialog.subjectTypeCB.setBackground(Color.WHITE);
        importDialog.subjectTypeCB.removeAllItems();
        for (int i = 0; i < SubjectType.values().length; i++) {
            importDialog.subjectTypeCB.addItem(SubjectType.values()[i]);
        }
        importDialog.subjectTypeCB.setSelectedItem(SubjectType.values()[1]);
        // not used anymore on server: remove later
        importDialog.subjectPersonalCommentTextArea.setEnabled(false);
        importDialog.subjectPersonalCommentTextArea.setEditable(false);
        importDialog.subjectPersonalCommentTextArea.setBackground(Color.LIGHT_GRAY);
        importDialog.subjectStudyIdentifierTF.setEnabled(false);
        importDialog.subjectStudyIdentifierTF.setEditable(false);
        importDialog.subjectStudyIdentifierTF.setBackground(Color.LIGHT_GRAY);
        importDialog.subjectStudyIdentifierTF.setText("");
    }

    private static void fixSubjectValuesInDialog(Subject subject, ImportDialog importDialog) {
        importDialog.subjectImageObjectCategoryCB.setEnabled(false);
        importDialog.subjectImageObjectCategoryCB.setBackground(Color.LIGHT_GRAY);
        if (subject.getImagedObjectCategory() != null) {
            importDialog.subjectImageObjectCategoryCB.setSelectedItem(subject.getImagedObjectCategory());
        }
        importDialog.subjectLanguageHemisphericDominanceCB.setEnabled(false);
        importDialog.subjectLanguageHemisphericDominanceCB.setBackground(Color.LIGHT_GRAY);
        if (subject.getLanguageHemisphericDominance() != null) {
            importDialog.subjectLanguageHemisphericDominanceCB.setSelectedItem(subject.getLanguageHemisphericDominance().getName());
        } else {
            importDialog.subjectLanguageHemisphericDominanceCB.setSelectedItem("");
        }
        importDialog.subjectManualHemisphericDominanceCB.setEnabled(false);
        importDialog.subjectManualHemisphericDominanceCB.setBackground(Color.LIGHT_GRAY);
        if (subject.getManualHemisphericDominance() != null) {
            importDialog.subjectManualHemisphericDominanceCB.setSelectedItem(subject.getManualHemisphericDominance().getName());
        } else {
            importDialog.subjectManualHemisphericDominanceCB.setSelectedItem("");
        }
        importDialog.subjectIsPhysicallyInvolvedCB.setEnabled(false);
        importDialog.subjectIsPhysicallyInvolvedCB.setBackground(Color.LIGHT_GRAY);
        importDialog.subjectIsPhysicallyInvolvedCB.setSelected(subject.isPhysicallyInvolved());
        importDialog.subjectTypeCB.setEnabled(false);
        importDialog.subjectTypeCB.setBackground(Color.LIGHT_GRAY);
        importDialog.subjectTypeCB.setSelectedItem(subject.getSubjectType());
        // not used anymore on server: remove later
        importDialog.subjectPersonalCommentTextArea.setEnabled(false);
        importDialog.subjectPersonalCommentTextArea.setEditable(false);
        importDialog.subjectPersonalCommentTextArea.setBackground(Color.LIGHT_GRAY);
        importDialog.subjectStudyIdentifierTF.setEnabled(false);
        importDialog.subjectStudyIdentifierTF.setEditable(false);
        importDialog.subjectStudyIdentifierTF.setBackground(Color.LIGHT_GRAY);
        importDialog.subjectStudyIdentifierTF.setText(subject.getStudyIdentifier());
    }

    private void updateExistingSubjects(Study study) {
        try {
            mainWindow.importDialog.existingSubjectsCB.setEnabled(false);
            mainWindow.importDialog.existingSubjectsCB.removeAllItems();
            List<Subject> subjects = serviceClient.findSubjectsByStudy(study.getId());
            if (subjects != null && !subjects.isEmpty()) {
                mainWindow.importDialog.existingSubjectsCB.setEnabled(true);
                for (Subject subject : subjects) {
                    mainWindow.importDialog.existingSubjectsCB.addItem(subject);
                }
            }
        } catch (Exception e) {
            LOG.error(e.getMessage(), e);
        }
    }

    private List<Examination> updateExaminations(Subject subject) {
        try {
            if (subject != null) {
                List<Examination> examinationList = serviceClient.findExaminationsBySubjectId(subject.getId());
                return examinationList;
            }
        } catch (Exception e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    /**
     * Examinations in Shanoir are related to study.
     * @param study
     * @throws ParseException
     */
    private void filterExistingExamsForSelectedStudy(Study study) {
        // manage list of existing exams, and check if study date matches
        mainWindow.importDialog.mrExaminationExistingExamCB.removeAllItems();
        mainWindow.importDialog.mrExaminationExistingExamCB.setEnabled(false);
        mainWindow.importDialog.mrExaminationNewExamCB.setEnabled(true);
        mainWindow.importDialog.mrExaminationNewExamCB.setSelected(true);
        // Exams exist, but maybe not for the study selected
        if (examinationsOfSubject != null && !examinationsOfSubject.isEmpty()) {
            List<Examination> examinationsFilteredByStudy = examinationsOfSubject.parallelStream()
                    .filter(e -> e.getStudyId().equals(study.getId()))
                    .collect(Collectors.toList());
            for (Iterator iterator = examinationsFilteredByStudy.iterator(); iterator.hasNext();) {
                Examination examination = (Examination) iterator.next();
                mainWindow.importDialog.mrExaminationExistingExamCB.addItem(examination); // I did not achieve to call this from within Lambda
                // Existing exam found with the same study date: preselect and do not propose new exam per default.
                LocalDate examinationLocalDate = examination.getExaminationDate().toInstant().atZone(ZoneId.of("Europe/Paris")).toLocalDate();
                LocalDate studyLocalDate = studyDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
                if (examinationLocalDate.isEqual(studyLocalDate)) {
                    mainWindow.importDialog.mrExaminationExistingExamCB.setEnabled(true);
                    mainWindow.importDialog.mrExaminationExistingExamCB.setSelectedItem(examination);
                    mainWindow.importDialog.mrExaminationNewExamCB.setSelected(false);
                }
            }
            // here we know, that for this study at least one exam exists (but not with the same study date)
            if (mainWindow.importDialog.mrExaminationExistingExamCB.getItemCount() > 0) {
                if (!mainWindow.importDialog.mrExaminationNewExamCB.isSelected()) {
                    mainWindow.importDialog.mrExaminationExistingExamCB.setEnabled(true);
                }
            // No exams exist already for this subject, so user has to create a new exam
            } else {
                mainWindow.importDialog.mrExaminationNewExamCB.setEnabled(false);
            }
        }
    }

    private void updateStudyCards(Study study) {
        mainWindow.importDialog.studyCardCB.removeAllItems();
        this.importStudyCardDocumentListener.cleanDefaultStudyCards();
        if (study.getStudyCards() != null) {
            for (StudyCard studyCard : study.getStudyCards()) {
                mainWindow.importDialog.studyCardCB.addItem(studyCard);
                this.importStudyCardDocumentListener.addDefaultStudyCard(studyCard);
            }
        }
    }

}
