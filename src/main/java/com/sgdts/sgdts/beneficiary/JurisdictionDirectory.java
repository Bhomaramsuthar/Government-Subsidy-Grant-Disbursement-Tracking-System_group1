package com.sgdts.sgdts.beneficiary;

import com.sgdts.sgdts.common.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
@RequiredArgsConstructor
public class JurisdictionDirectory {
    private final JdbcTemplate jdbc;

    public List<District> districts() {
        return jdbc.query("select state_name, district_name from analytics_jurisdictions where active=true order by state_name, district_name",
                (row, number) -> new District(row.getString(1), row.getString(2)));
    }

    public District resolve(String state, String district) {
        if (state == null || district == null || state.isBlank() || district.isBlank()) {
            throw new BusinessException("Select a state and district");
        }
        var matches = jdbc.query("""
                select state_name, district_name from analytics_jurisdictions
                where lower(trim(state_name)) = lower(trim(?)) and lower(trim(district_name)) = lower(trim(?)) and active=true
                """, (row, number) -> new District(row.getString(1), row.getString(2)), state, district);
        if (matches.size() != 1) throw new BusinessException("Select a valid district within the selected state");
        return matches.getFirst();
    }

    public record District(String state, String district) {}
}
