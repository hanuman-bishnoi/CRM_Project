package com.agency.crm.common.web;

import com.agency.crm.common.exception.ApiException;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public record BulkResult(List<Long> succeeded, List<Failure> failed) {
    /** Each invocation should call the existing transactional single-record operation. */
    public static BulkResult apply(List<Long> ids, Consumer<Long> operation) {
        var succeeded = new ArrayList<Long>();
        var failed = new ArrayList<Failure>();
        for (Long id : ids.stream().distinct().toList()) {
            try {
                operation.accept(id);
                succeeded.add(id);
            } catch (ApiException exception) {
                failed.add(new Failure(id, exception.getErrorCode(), exception.getMessage()));
            } catch (org.springframework.dao.OptimisticLockingFailureException exception) {
                failed.add(new Failure(id, "CONCURRENT_CHANGE", "This record changed. Refresh and try again."));
            }
        }
        return new BulkResult(List.copyOf(succeeded), List.copyOf(failed));
    }

    public record Failure(Long id, String code, String message) {}
}
