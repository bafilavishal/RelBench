package RelBench.demo.Dto;

import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

public class AnalysisResponse {

    Long id;
    String mode;
    String sql;
    PlanNode rootPlan;
    double PlanningTimeMs;
    double executionTimeMs;
    List<Finding> findings;
    String rawPlan;
    Instant createdAt;
}

