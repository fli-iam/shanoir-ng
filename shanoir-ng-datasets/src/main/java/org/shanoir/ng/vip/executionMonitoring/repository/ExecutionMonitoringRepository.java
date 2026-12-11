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

package org.shanoir.ng.vip.executionMonitoring.repository;

import java.util.List;
import java.util.Optional;

import org.shanoir.ng.vip.executionMonitoring.model.ExecutionMonitoring;
import org.shanoir.ng.vip.executionMonitoring.model.ExecutionStatus;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface ExecutionMonitoringRepository extends CrudRepository<ExecutionMonitoring, Long> {

    Optional<ExecutionMonitoring> findByIdentifier(@Param("identifier") String identifier);

    List<ExecutionMonitoring> findByStatusAndStartDateGreaterThanEqual(@Param("status") ExecutionStatus status, @Param("startDate") Long startDate);

    @Query("SELECT e FROM ExecutionMonitoring e WHERE e.status = :status")
    List<ExecutionMonitoring> findAllByStatus(@Param("status") ExecutionStatus status);
}
