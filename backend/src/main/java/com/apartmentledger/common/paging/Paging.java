package com.apartmentledger.common.paging;

import com.apartmentledger.common.exception.BadRequestException;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** Long lists a page at a time. */
public final class Paging {

    public static final int MAX_SIZE = 200;
    /** The most rows an endpoint without pages returns. Above it only the paged endpoint answers. */
    public static final long MAX_UNPAGED = 5_000;

    private Paging() {
    }

    /** {@code sort} must be a total order (end with the id), or rows could repeat or go missing between pages. */
    public static <T> Page<T> find(JpaSpecificationExecutor<T> repository, Specification<T> filter, int page, int size, Sort sort) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BadRequestException("page must be 0 or more and size between 1 and " + MAX_SIZE);
        }
        Page<T> result = repository.findAll(filter, PageRequest.of(page, size, sort));
        // The list can get shorter while someone is on its last page: show the new last page, not an empty one.
        if (result.isEmpty() && result.getTotalElements() > 0) {
            result = repository.findAll(filter, PageRequest.of(result.getTotalPages() - 1, size, sort));
        }
        return result;
    }

    /** Refuses a whole list that is too long to send; cutting it short would look like missing money. */
    public static void requireUnpagedSize(long rows) {
        if (rows > MAX_UNPAGED) {
            throw new BadRequestException("This list is too long to load at once. Please update the app to the latest version.");
        }
    }

    /** Case-insensitive "contains" for text a person typed; % and _ have no special meaning. */
    public static Predicate contains(CriteriaBuilder cb, Expression<String> field, String text) {
        String escaped = text.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return cb.like(cb.lower(field), "%" + escaped + "%", '\\');
    }

    public static boolean given(String text) {
        return text != null && !text.isBlank();
    }
}
