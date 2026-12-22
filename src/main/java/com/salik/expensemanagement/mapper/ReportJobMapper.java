package com.salik.expensemanagement.mapper;

import com.salik.expensemanagement.dto.response.ReportJobResponse;
import com.salik.expensemanagement.model.ReportJob;
import org.springframework.stereotype.Component;

/**
 * Converts the ReportJob document (what MongoDB stores) into the JSON response. It only copies fields.
 */
@Component
public class ReportJobMapper {

    public ReportJobResponse toResponse(ReportJob job) {
        return new ReportJobResponse(
                job.getId(),
                job.getYear(),
                job.getMonth(),
                job.getStatus(),
                job.getRequestedBy(),
                job.getResult(),
                job.getErrorMessage(),
                job.getCreatedAt(),
                job.getCompletedAt());
    }
}
