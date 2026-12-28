package RelBench.demo.Service;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import org.springframework.stereotype.Service;

@Service
@AllArgsConstructor
@Getter
@Setter
public class QueryService {
    public String getStatus( ) {

        return "ScanCost application is running successfully!";
    }
}
