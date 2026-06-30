package edu.utem.ftmk.masakgramprompt.repository;

import edu.utem.ftmk.masakgramprompt.model.PromptTechnique;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class PromptTechniqueRepository {

    private final JdbcTemplate jdbc;

    public PromptTechniqueRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private RowMapper<PromptTechnique> rowMapper() {
        return (rs, rowNum) -> {
            PromptTechnique t = new PromptTechnique();
            t.setTechniqueId(rs.getInt("technique_id"));
            t.setTechniqueName(rs.getString("technique_name"));
            t.setSystemPromptFile(rs.getString("system_prompt_file"));
            t.setUserPromptFile(rs.getString("user_prompt_file"));
            t.setPromptVersion(rs.getString("prompt_version"));
            t.setDescription(rs.getString("description"));
            return t;
        };
    }

    public List<PromptTechnique> findAll() {
        return jdbc.query("SELECT * FROM prompt_technique", rowMapper());
    }

    public PromptTechnique findById(int techniqueId) {
        return jdbc.queryForObject(
            "SELECT * FROM prompt_technique WHERE technique_id = ?",
            rowMapper(), techniqueId);
    }
}