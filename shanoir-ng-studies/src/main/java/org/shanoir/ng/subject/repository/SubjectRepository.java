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

package org.shanoir.ng.subject.repository;

import java.util.List;
import java.util.Optional;

import org.shanoir.ng.shared.core.model.IdName;
import org.shanoir.ng.subject.model.Subject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for Subject.
 *
 * mkain: For the method findSubjectFromCenterCode I would have preferred to use
 * JPQL or Spring Data Jpa with method names. Both did not work for me: 1) JPQL
 * does not support "limit 1". With JPQL I would have to use Pageable to implement
 * the same, but as I want to give back one subject, I see no sense in asking the
 * caller to work with PageRequest(0,1), what looks strange too. 2) With Spring
 * Data Jpa I was not able to combine findFirstByOrderDesc and StartsWith, that
 * is why I am using nativeQuery here.
 *
 * @author msimon
 * @author mkain
 */
public interface SubjectRepository extends JpaRepository<Subject, Long>, SubjectRepositoryCustom {

    @EntityGraph(attributePaths = {"pseudonymusHashValues", "study.tags", "study.studyUserList", "study.studyUserList.studyUserRights"})
    Optional<Subject> findById(Long id);

    @EntityGraph(attributePaths = {"study.studyUserList"})
    List<Subject> findAllById(Iterable<Long> ids);

    @EntityGraph(attributePaths = {"tags", "pseudonymusHashValues"})
    List<Subject> findWithTagsByIdIn(Iterable<Long> ids);

    List<Subject> findByName(String name);

    Subject findByStudyIdAndName(Long studyId, String name);

    List<Subject> findByStudyIdAndNameIn(Long studyId, Iterable<String> names);

    @EntityGraph(attributePaths = {"study.tags"})
    Subject findFirstByIdentifierAndStudyIdIn(String identifier, Iterable<Long> studyIds);

    @NativeQuery("SELECT * FROM subject WHERE name LIKE :centerCode AND name REGEXP '^[0-9]+$' AND CHAR_LENGTH(name) IN (7, 8) ORDER BY name DESC LIMIT 1")
    Subject findSubjectFromCenterCode(@Param("centerCode") String centerCode);

    Page<Subject> findByNameContaining(String name, Pageable pageable);

    @EntityGraph(attributePaths = {"tags"})
    Page<Subject> findDistinctByPreclinicalIsFalseAndNameContainingAndStudyIdIn(String name, Pageable pageable, Iterable<Long> studyIds);

    /**
     * Returns all instances of the type.
     *
     * @return all entities
     */
    Iterable<Subject> findByStudyIdIn(Iterable<Long> studyIds);

    Iterable<Subject> findByStudyIdInAndIdIn(Iterable<Long> studyIds, Iterable<Long> ids);

    @EntityGraph(attributePaths = {"study.studyUserList"})
    List<Subject> findByPreclinical(boolean preclinical);

    boolean existsByStudyIdAndName(Long studyId, String name);

    @Query("SELECT s.name FROM Subject s WHERE s.study.id = :studyId AND s.name LIKE CONCAT(:prefix, '%')")
    List<String> findNamesByStudyIdAndNameStartingWith(@Param("studyId") Long studyId, @Param("prefix") String prefix);

    List<Subject> findByStudy_Id(Long studyId);

    List<Subject> findByStudyIdAndStudy_StudyUserList_UserId(Long studyId, Long userId);

    @Query("SELECT s.study.id, COUNT(s) FROM Subject s GROUP BY s.study.id")
    List<Object[]> countByStudyIdGroupBy();

    @Query("""
            select new org.shanoir.ng.shared.core.model.IdName(s.id, s.name)
            from Subject s
            where s.id in :ids
            """)
    List<IdName> findNamesByIdIn(@Param("ids") Iterable<Long> ids);
}
