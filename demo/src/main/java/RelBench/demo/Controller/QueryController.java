package RelBench.demo.Controller;

import RelBench.demo.Service.QueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/queries")
@RequiredArgsConstructor
public class QueryController {
    private final QueryService queryService;

    @GetMapping("/status")
    public String getStatus() {
        return queryService.getStatus();
    }
}
