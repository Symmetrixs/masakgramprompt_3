package edu.utem.ftmk.masakgramprompt.controller;

import edu.utem.ftmk.masakgramprompt.model.LlmModel;
import edu.utem.ftmk.masakgramprompt.model.PromptTechnique;
import edu.utem.ftmk.masakgramprompt.repository.LlmModelRepository;
import edu.utem.ftmk.masakgramprompt.repository.PromptTechniqueRepository;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class ModelController {

    private final LlmModelRepository modelRepo;
    private final PromptTechniqueRepository techniqueRepo;

    public ModelController(LlmModelRepository modelRepo,
                           PromptTechniqueRepository techniqueRepo) {
        this.modelRepo     = modelRepo;
        this.techniqueRepo = techniqueRepo;
    }

    // GET /api/models — returns all 4 LLMs
    @GetMapping("/models")
    public List<LlmModel> getModels() {
        return modelRepo.findAll();
    }

    // GET /api/techniques — returns all 4 prompt techniques
    @GetMapping("/techniques")
    public List<PromptTechnique> getTechniques() {
        return techniqueRepo.findAll();
    }
}