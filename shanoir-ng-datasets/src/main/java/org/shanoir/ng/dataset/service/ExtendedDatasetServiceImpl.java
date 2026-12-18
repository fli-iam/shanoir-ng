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
package org.shanoir.ng.dataset.service;

import org.shanoir.ng.dataset.modality.BidsDataset;
import org.shanoir.ng.dataset.modality.EegDataset;
import org.shanoir.ng.dataset.modality.MrDataset;
import org.shanoir.ng.dataset.repository.DatasetRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Dataset service implementation dedicated to class inheriting Dataset.class
 * At the moment, it's gathering:
 * - BIDS
 * - MR
 * - EEG
 *
 */
@Service
public class ExtendedDatasetServiceImpl implements ExtendedDatasetService {

    @Autowired
    private DatasetRepository repository;

    public void loadMrFields(MrDataset mrDataset) {
        MrDataset mr = repository.findByIdWithMrData(mrDataset.getId());
        mrDataset.setEchoTime(mr.getEchoTime());
        mrDataset.setFlipAngle(mr.getFlipAngle());
        mrDataset.setInversionTime(mr.getInversionTime());
        mrDataset.setRepetitionTime(mr.getRepetitionTime());
    }

    public void loadEegFields(EegDataset eegDataset) {
        EegDataset eeg = repository.findByIdWithEegData(eegDataset.getId());
        eegDataset.setChannels(eeg.getChannels());
        eegDataset.setEvents(eeg.getEvents());
    }

    public void loadBidsFields(BidsDataset bidsDataset) {
        String path = repository.findDatasetIdAndFilePath(bidsDataset.getId());
        bidsDataset.setFileName(path.substring(path.lastIndexOf('/') + 1));
    }
}
