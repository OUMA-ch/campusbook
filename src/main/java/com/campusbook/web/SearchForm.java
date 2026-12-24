package com.campusbook.web;

import java.util.List;

/** The fields of the search page, as typed. */
public record SearchForm(String date, String start, String end, String capacity, List<Long> equipmentIds) {

    public SearchForm {
        equipmentIds = equipmentIds == null ? List.of() : equipmentIds;
    }
}
