package com.example.unimate.service;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.query.Query;

// Share the same pagination rules across MongoDB searches.
class Lists {
    static Query page(Query query, Pageable page) {
        // Cap the page at 100 and use the ID to break ties in the existing sort.
        int size = Math.min(page.getPageSize(), 100);
        return query.with(Sort.by("id")).skip((long) page.getPageNumber() * size).limit(size);
    }
}
