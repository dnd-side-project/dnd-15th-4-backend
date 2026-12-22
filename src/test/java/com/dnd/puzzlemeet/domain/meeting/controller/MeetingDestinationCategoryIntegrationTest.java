package com.dnd.puzzlemeet.domain.meeting.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dnd.puzzlemeet.TestcontainersConfiguration;
import com.dnd.puzzlemeet.domain.meeting.dto.MeetingCreateRequest;
import com.dnd.puzzlemeet.domain.meeting.dto.MeetingUpdateRequest;
import com.dnd.puzzlemeet.domain.meeting.entity.Meeting;
import com.dnd.puzzlemeet.domain.meeting.repository.MeetingRepository;
import com.dnd.puzzlemeet.domain.meeting.service.MeetingService;
import com.dnd.puzzlemeet.domain.place.entity.PlaceCategory;
import com.dnd.puzzlemeet.domain.user.entity.User;
import com.dnd.puzzlemeet.domain.user.repository.UserRepository;
import com.dnd.puzzlemeet.global.s3.AmazonS3Manager;
import com.dnd.puzzlemeet.global.security.service.JwtProvider;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MeetingDestinationCategoryIntegrationTest {

  private static final LocalDateTime MEETING_AT = LocalDateTime.now().plusDays(7).withNano(0);
  private static final double LATITUDE = 37.52831234567;
  private static final double LONGITUDE = 126.93201234567;

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private JwtProvider jwtProvider;
  @Autowired private EntityManager entityManager;
  @Autowired private UserRepository userRepository;
  @Autowired private MeetingRepository meetingRepository;
  @Autowired private MeetingService meetingService;
  @MockitoBean private AmazonS3Manager amazonS3Manager;

  private User user;

  @BeforeEach
  void setUp() {
    user = userRepository.save(new User(87_001L, "방장", "https://img.example/user.png"));
    given(amazonS3Manager.generatePuzzleKeyName(any())).willReturn("puzzles/test.png");
    given(amazonS3Manager.uploadFile(any(), any())).willReturn("https://img.example/puzzle.png");
  }

  @ParameterizedTest
  @EnumSource(PlaceCategory.class)
  @DisplayName("모든 카테고리가 DB ENUM에 저장된다")
  void storesEveryCategory(PlaceCategory category) throws Exception {
    assertThat(create(category).getDestinationCategory()).isEqualTo(category);
  }

  @Test
  @DisplayName("상세와 목록 응답에 카테고리가 담긴다")
  void returnsCategoryInDetailAndList() throws Exception {
    Meeting meeting = create(PlaceCategory.PARK);

    mockMvc
        .perform(
            get("/api/v1/meetings/{meetingId}", meeting.getId())
                .header("Authorization", authorization()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.destinationCategory").value("PARK"));
    mockMvc
        .perform(get("/api/v1/meetings").header("Authorization", authorization()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].destinationCategory").value("PARK"));
  }

  @Test
  @DisplayName("카테고리 없이 생성할 수 있다")
  void createsWithoutCategory() throws Exception {
    assertThat(create(null).getDestinationCategory()).isNull();
  }

  @Test
  @DisplayName("같은 목적지를 다시 보내면 카테고리를 유지한다")
  void keepsCategoryWhenDestinationIsSame() throws Exception {
    Meeting meeting = create(PlaceCategory.PARK);

    Meeting updated = update(meeting, "한강공원", LATITUDE, null);

    assertThat(updated.getDestinationCategory()).isEqualTo(PlaceCategory.PARK);
  }

  @Test
  @DisplayName("카테고리 없이 목적지를 바꾸면 카테고리를 비운다")
  void clearsCategoryWhenDestinationChanges() throws Exception {
    Meeting meeting = create(PlaceCategory.PARK);

    Meeting updated = update(meeting, "강남역", 37.4979, null);

    assertThat(updated.getDestinationCategory()).isNull();
  }

  @Test
  @DisplayName("카테고리만 보내면 그 값으로 바꾼다")
  void changesCategoryOnly() throws Exception {
    Meeting meeting = create(PlaceCategory.PARK);

    Meeting updated = update(meeting, null, null, PlaceCategory.CAFE);

    assertThat(updated.getDestinationCategory()).isEqualTo(PlaceCategory.CAFE);
  }

  private Meeting create(PlaceCategory category) throws Exception {
    MeetingCreateRequest request =
        new MeetingCreateRequest(
            "새 약속", MEETING_AT, "한강공원", LATITUDE, LONGITUDE, category, 6, null, null, false, false);
    mockMvc
        .perform(
            multipart("/api/v1/meetings")
                .file(
                    new MockMultipartFile(
                        "request",
                        "",
                        MediaType.APPLICATION_JSON_VALUE,
                        objectMapper.writeValueAsBytes(request)))
                .file(
                    new MockMultipartFile(
                        "image", "puzzle.png", MediaType.IMAGE_PNG_VALUE, new byte[] {1}))
                .header("Authorization", authorization()))
        .andExpect(status().isCreated());
    return reload(meetingRepository.findAll().getFirst().getId());
  }

  private Meeting update(
      Meeting meeting, String destination, Double latitude, PlaceCategory category) {
    meetingService.updateMeeting(
        user.getId(),
        meeting.getId(),
        new MeetingUpdateRequest(
            null,
            null,
            destination,
            latitude,
            latitude == null ? null : LONGITUDE,
            category,
            null));
    return reload(meeting.getId());
  }

  private Meeting reload(Long meetingId) {
    entityManager.flush();
    entityManager.clear();
    return meetingRepository.findById(meetingId).orElseThrow();
  }

  private String authorization() {
    return "Bearer " + jwtProvider.createAccessToken(user.getId());
  }
}
