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

package org.shanoir.ng.dataset.modality;

import org.shanoir.ng.dataset.dto.DatasetDTO;

public class BidsDatasetDTO extends DatasetDTO {

    /** BIDS folder the dataset was imported from (anat, eeg, ieeg...), only set for BIDS datasets. */
    private String bidsDataType;

    /** Name of the stored file (as in the download), only set for BIDS datasets. */
    private String fileName;

    public String getBidsDataType() {
        return bidsDataType;
    }

    public void setBidsDataType(String bidsDataType) {
        this.bidsDataType = bidsDataType;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }
}
