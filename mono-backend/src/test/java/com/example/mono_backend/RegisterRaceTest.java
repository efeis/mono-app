// REGISTER RACE TEST
// full spring context, but the "username exists?" check is forced to say no, so the
// second registration of the same name reaches the db and hits the unique constraint
package com.example.mono_backend;

import com.example.mono_backend.repository.SessionRepository;
import com.example.mono_backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@AutoConfigureTestDatabase(replace = Replace.ANY)
@DirtiesContext // the spied repository should not leak into other test classes
class RegisterRaceTest {

    @Autowired MockMvc mockMvc;
    @Autowired SessionRepository sessionRepo;
    @MockitoSpyBean UserRepository userRepo;

    @Test
    void duplicateUsernameReachingTheDb_returnsTaken_not500() throws Exception {
        sessionRepo.deleteAll();
        userRepo.deleteAll();
        doReturn(false).when(userRepo).existsByUsernameIgnoreCase(anyString()); // simulate the race

        String body = "{\"username\":\"frodo\",\"password\":\"ringbearer\"}";
        mockMvc.perform(post("/api/users/register").contentType(MediaType.APPLICATION_JSON).content(body))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.result").value("ok"));
        mockMvc.perform(post("/api/users/register").contentType(MediaType.APPLICATION_JSON).content(body))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.result").value("taken"))
               .andExpect(jsonPath("$.token").doesNotExist());

        assertEquals(1, userRepo.count());
    }
}
