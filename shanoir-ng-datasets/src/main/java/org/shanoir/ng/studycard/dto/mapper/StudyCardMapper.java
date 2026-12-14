package org.shanoir.ng.studycard.dto.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Named;
import org.shanoir.ng.studycard.model.StudyCard;

@Mapper(componentModel = "spring")
public interface StudyCardMapper {

    ////// Entity to DTO

    @Named("id")
    default Long studyCardToLongId(StudyCard card) {
        if (card == null) {
            return null;
        }
        return card.getId();
    }
}
