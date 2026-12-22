package com.salik.expensemanagement.repository;

import com.salik.expensemanagement.model.ReportJob;
import org.springframework.data.mongodb.repository.MongoRepository;

/**
 * Database access for background report jobs.
 * The built-in save and findById are all it needs: save a job, update it, look it up by id.
 */
public interface ReportJobRepository extends MongoRepository<ReportJob, String> {
}
