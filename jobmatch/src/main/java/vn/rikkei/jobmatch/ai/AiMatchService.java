package vn.rikkei.jobmatch.ai;

import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class AiMatchService {

    private final LlmProperties llmProperties;

    public AiMatchService(LlmProperties llmProperties) {
        this.llmProperties = llmProperties;
    }

    public CvMatchResponse match(CvMatchRequest request) {
        int limit = request.effectiveLimit();
        // Phần gọi LLM, kiểm tra đầu ra và xử lý lỗi sẽ được tích hợp ở Mục 4.3.2 - 4.3.4
        return new CvMatchResponse(List.of(), null, List.of(), llmProperties.getModel());
    }
}

