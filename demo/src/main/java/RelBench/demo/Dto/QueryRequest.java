package RelBench.demo.Dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;


public class QueryRequest {
    @NotBlank
    @Size(max = 400)
    String sql;
}
