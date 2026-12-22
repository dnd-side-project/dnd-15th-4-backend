package com.dnd.puzzlemeet.domain.meeting.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dnd.puzzlemeet.TestcontainersConfiguration;
import com.dnd.puzzlemeet.domain.meeting.dto.MeetingCreateRequest;
import com.dnd.puzzlemeet.domain.meeting.dto.MeetingJoinRequest;
import com.dnd.puzzlemeet.domain.meeting.entity.Meeting;
import com.dnd.puzzlemeet.domain.meeting.entity.MeetingMember;
import com.dnd.puzzlemeet.domain.meeting.entity.MeetingMemberRole;
import com.dnd.puzzlemeet.domain.meeting.entity.MeetingMemberStatus;
import com.dnd.puzzlemeet.domain.meeting.entity.MeetingStatus;
import com.dnd.puzzlemeet.domain.meeting.repository.MeetingMemberRepository;
import com.dnd.puzzlemeet.domain.meeting.repository.MeetingRepository;
import com.dnd.puzzlemeet.domain.puzzle.repository.MemberImageRepository;
import com.dnd.puzzlemeet.domain.user.entity.User;
import com.dnd.puzzlemeet.domain.user.repository.UserRepository;
import com.dnd.puzzlemeet.global.response.ErrorCode;
import com.dnd.puzzlemeet.global.s3.AmazonS3Manager;
import com.dnd.puzzlemeet.global.security.service.JwtProvider;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MeetingTimeConflictIntegrationTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 30);
  private static final LocalDateTime MEETING_AT = NOW.withHour(18).withMinute(0);

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private JwtProvider jwtProvider;
  @Autowired private UserRepository userRepository;
  @Autowired private MeetingRepository meetingRepository;
  @Autowired private MeetingMemberRepository meetingMemberRepository;
  @Autowired private MemberImageRepository memberImageRepository;
  @MockitoBean private AmazonS3Manager amazonS3Manager;

  private User user;
  private User otherUser;

  @BeforeEach
  void setUp() {
    user = userRepository.save(new User(86_001L, "참여자", "https://img.example/user.png"));
    otherUser = userRepository.save(new User(86_002L, "다른 참여자", "https://img.example/other.png"));
    given(amazonS3Manager.generatePuzzleKeyName(any())).willReturn("puzzles/test.png");
    given(amazonS3Manager.uploadFile(any(), any())).willReturn("https://img.example/puzzle.png");
  }

  @ParameterizedTest
  @CsvSource({"-1, false", "0, false", "1, true", "150, true", "151, false"})
  @DisplayName("현재 시각 초과부터 이동 중인 약속 시각까지의 요청만 충돌로 조회된다")
  void findsConflictOnlyWithinBlockedInterval(int minutesAfterNow, boolean expected) {
    saveMovingMember(MEETING_AT, MeetingMemberRole.HOST);

    assertThat(
            meetingMemberRepository.existsMovingMeetingTimeConflict(
                user.getId(), NOW, NOW.plusMinutes(minutesAfterNow)))
        .isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource({
    "IN_PROGRESS, MOVING, true",
    "IN_PROGRESS, NOT_STARTED, false",
    "IN_PROGRESS, ARRIVED, false",
    "WAITING, MOVING, false",
    "COMPLETED, MOVING, false",
    "CANCELED, MOVING, false"
  })
  @DisplayName("약속이 진행 중이고 본인이 이동 중인 경우에만 시간 충돌이 발생한다")
  void requiresBothMeetingAndMemberStates(
      MeetingStatus meetingStatus, MeetingMemberStatus memberStatus, boolean expected) {
    Meeting meeting = saveMeeting(user, MEETING_AT, "STATE001");
    switch (meetingStatus) {
      case IN_PROGRESS -> meeting.start();
      case COMPLETED -> meeting.complete();
      case CANCELED -> meeting.cancel();
      case WAITING -> {}
    }
    MeetingMember member = saveMember(meeting, user, MeetingMemberRole.HOST);
    switch (memberStatus) {
      case MOVING -> member.depart();
      case ARRIVED -> member.arrive();
      case NOT_STARTED -> {}
    }

    assertThat(
            meetingMemberRepository.existsMovingMeetingTimeConflict(
                user.getId(), NOW, NOW.plusHours(1)))
        .isEqualTo(expected);
  }

  @ParameterizedTest
  @EnumSource(MeetingMemberRole.class)
  @DisplayName("방장과 일반 참여자 모두 이동 중인 약속의 시간 제한을 받는다")
  void appliesToBothMemberRoles(MeetingMemberRole role) {
    saveMovingMember(MEETING_AT, role);

    assertThat(
            meetingMemberRepository.existsMovingMeetingTimeConflict(user.getId(), NOW, MEETING_AT))
        .isTrue();
  }

  @Test
  @DisplayName("다른 참여자가 이동 중이어도 본인이 출발 전이면 시간 충돌이 발생하지 않는다")
  void ignoresOtherMembersMovement() {
    MeetingMember movingMember = saveMovingMember(MEETING_AT, MeetingMemberRole.HOST);
    saveMember(movingMember.getMeeting(), otherUser, MeetingMemberRole.GUEST);

    assertThat(
            meetingMemberRepository.existsMovingMeetingTimeConflict(
                otherUser.getId(), NOW, NOW.plusHours(1)))
        .isFalse();
  }

  @Test
  @DisplayName("이미 예정 시각이 지난 약속으로 이동 중이어도 미래 약속을 차단하지 않는다")
  void ignoresMovingMeetingWhoseTimeHasPassed() {
    saveMovingMember(NOW.minusMinutes(1), MeetingMemberRole.HOST);

    assertThat(
            meetingMemberRepository.existsMovingMeetingTimeConflict(
                user.getId(), NOW, NOW.plusHours(1)))
        .isFalse();
  }

  @ParameterizedTest
  @CsvSource({"-1, 409", "0, 409", "1, 201"})
  @DisplayName("생성 API는 이동 중인 약속 시각까지 거절하고 그 이후에는 생성한다")
  void creationApiEnforcesTimeBoundary(int minutesAfterMeeting, int expectedStatus)
      throws Exception {
    LocalDateTime meetingAt = LocalDateTime.now().plusHours(3).withNano(0);
    saveMovingMember(meetingAt, MeetingMemberRole.HOST);
    long meetingCount = meetingRepository.count();
    long memberCount = meetingMemberRepository.count();
    long imageCount = memberImageRepository.count();

    ResultActions response =
        postMultipart(
            "/api/v1/meetings", createRequest(meetingAt.plusMinutes(minutesAfterMeeting)));
    response.andExpect(status().is(expectedStatus));

    if (expectedStatus == 409) {
      assertTimeConflict(response);
      assertThat(meetingRepository.count()).isEqualTo(meetingCount);
      assertThat(meetingMemberRepository.count()).isEqualTo(memberCount);
      assertThat(memberImageRepository.count()).isEqualTo(imageCount);
      verifyNoInteractions(amazonS3Manager);
    } else {
      assertThat(meetingRepository.count()).isEqualTo(meetingCount + 1);
      assertThat(meetingMemberRepository.count()).isEqualTo(memberCount + 1);
      assertThat(memberImageRepository.count()).isEqualTo(imageCount + 1);
    }
  }

  @ParameterizedTest
  @CsvSource({"-1, 409", "0, 409", "1, 200"})
  @DisplayName("참여 API는 이동 중인 약속 시각까지 거절하고 그 이후에는 참여를 허용한다")
  void joinApiEnforcesTimeBoundary(int minutesAfterMeeting, int expectedStatus) throws Exception {
    LocalDateTime meetingAt = LocalDateTime.now().plusHours(3).withNano(0);
    saveMovingMember(meetingAt, MeetingMemberRole.GUEST);
    Meeting target = saveMeeting(otherUser, meetingAt.plusMinutes(minutesAfterMeeting), "TARGET01");
    saveMember(target, otherUser, MeetingMemberRole.HOST);
    long memberCount = meetingMemberRepository.count();
    long imageCount = memberImageRepository.count();

    ResultActions response =
        postMultipart(
            "/api/v1/meetings/members",
            new MeetingJoinRequest(target.getInviteCode(), null, false, false));
    response.andExpect(status().is(expectedStatus));

    if (expectedStatus == 409) {
      assertTimeConflict(response);
      assertThat(meetingMemberRepository.existsByMeetingIdAndUserId(target.getId(), user.getId()))
          .isFalse();
      assertThat(meetingMemberRepository.count()).isEqualTo(memberCount);
      assertThat(memberImageRepository.count()).isEqualTo(imageCount);
      verifyNoInteractions(amazonS3Manager);
    } else {
      assertThat(meetingMemberRepository.existsByMeetingIdAndUserId(target.getId(), user.getId()))
          .isTrue();
      assertThat(meetingMemberRepository.count()).isEqualTo(memberCount + 1);
      assertThat(memberImageRepository.count()).isEqualTo(imageCount + 1);
    }
  }

  @Test
  @DisplayName("이미 참여한 이동 중 약속에 다시 참여하면 기존 중복 참여 오류를 반환한다")
  void preservesAlreadyJoinedError() throws Exception {
    MeetingMember member =
        saveMovingMember(LocalDateTime.now().plusHours(3), MeetingMemberRole.GUEST);

    postMultipart(
            "/api/v1/meetings/members",
            new MeetingJoinRequest(member.getMeeting().getInviteCode(), null, false, false))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MEETING_MEMBER_ALREADY_JOINED"));
    verifyNoInteractions(amazonS3Manager);
  }

  @Test
  @DisplayName("생성 요청의 과거 시각은 기존 미래 시각 검증으로 거절한다")
  void preservesFutureValidation() throws Exception {
    postMultipart("/api/v1/meetings", createRequest(LocalDateTime.now().minusMinutes(1)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    assertThat(meetingRepository.count()).isZero();
    verifyNoInteractions(amazonS3Manager);
  }

  private MeetingMember saveMovingMember(LocalDateTime meetingAt, MeetingMemberRole role) {
    User host = role == MeetingMemberRole.HOST ? user : otherUser;
    Meeting meeting = saveMeeting(host, meetingAt, "MOVING01");
    meeting.start();
    if (role == MeetingMemberRole.GUEST) {
      saveMember(meeting, host, MeetingMemberRole.HOST);
    }
    MeetingMember member = saveMember(meeting, user, role);
    member.depart();
    return member;
  }

  private Meeting saveMeeting(User host, LocalDateTime meetingAt, String inviteCode) {
    return meetingRepository.save(
        new Meeting(
            host,
            "시간 충돌 검증 약속",
            meetingAt,
            "서울 여의도 한강공원",
            null,
            BigDecimal.valueOf(37.5283),
            BigDecimal.valueOf(126.9320),
            null,
            500,
            6,
            inviteCode,
            null));
  }

  private MeetingMember saveMember(Meeting meeting, User participant, MeetingMemberRole role) {
    return meetingMemberRepository.save(
        new MeetingMember(
            meeting,
            participant,
            role,
            participant.getNickname(),
            "https://img.example/profile.png"));
  }

  private MeetingCreateRequest createRequest(LocalDateTime requestedAt) {
    return new MeetingCreateRequest(
        "새 약속", requestedAt, "서울 여의도 한강공원", 37.5283, 126.9320, null, 6, null, null, false, false);
  }

  private ResultActions postMultipart(String path, Object request) throws Exception {
    return mockMvc.perform(
        multipart(path)
            .file(
                new MockMultipartFile(
                    "request",
                    "",
                    MediaType.APPLICATION_JSON_VALUE,
                    objectMapper.writeValueAsBytes(request)))
            .file(
                new MockMultipartFile(
                    "image", "puzzle.png", MediaType.IMAGE_PNG_VALUE, new byte[] {1}))
            .header("Authorization", "Bearer " + jwtProvider.createAccessToken(user.getId())));
  }

  private void assertTimeConflict(ResultActions response) throws Exception {
    response
        .andExpect(jsonPath("$.code").value("MEETING_TIME_CONFLICT"))
        .andExpect(jsonPath("$.message").value(ErrorCode.MEETING_TIME_CONFLICT.getMessage()))
        .andExpect(jsonPath("$.data").doesNotExist());
  }
}
