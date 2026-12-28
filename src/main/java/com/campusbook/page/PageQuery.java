package com.campusbook.page;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.campusbook.error.InvalidRequestException;

/** The page asked by the client: ?page=0&size=20. Both are optional, the first page is 0. */
public record PageQuery(Integer page, Integer size) {

    static final int DEFAULT_SIZE = 20;
    static final int MAX_SIZE = 100;

    /**
     * The id grows with each creation. It is safer than created_at, which is a local time and
     * goes back one hour when the clocks change.
     */
    public Pageable newestFirst() {
        return sortedBy(Sort.by(Sort.Direction.DESC, "id"));
    }

    /** For a query that has its own order. */
    public Pageable unsorted() {
        return sortedBy(Sort.unsorted());
    }

    private Pageable sortedBy(Sort sort) {
        int number = page == null ? 0 : page;
        int length = size == null ? DEFAULT_SIZE : size;
        if (length < 1 || length > MAX_SIZE) {
            throw new InvalidRequestException("La taille de la page doit être entre 1 et " + MAX_SIZE + ".");
        }
        // The database offset (page * size) must fit in an int.
        if (number < 0 || (long) number * length > Integer.MAX_VALUE) {
            throw new InvalidRequestException("Le numéro de page n'est pas valide.");
        }
        return PageRequest.of(number, length, sort);
    }
}
