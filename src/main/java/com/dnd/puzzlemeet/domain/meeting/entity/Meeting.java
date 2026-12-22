package com.dnd.puzzlemeet.domain.meeting.entity;

import com.dnd.puzzlemeet.domain.place.entity.PlaceCategory;
import com.dnd.puzzlemeet.domain.user.entity.User;
import com.dnd.puzzlemeet.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "meetings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Meeting extends BaseTimeEntity {

  private static final int COORDINATE_SCALE = 7;

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "host_user_id")
  private User hostUser;

  @Column(nullable = false, length = 50)
  private String title;

  @Column(nullable = false)
  private LocalDateTime meetingAt;

  @Column(nullable = false, length = 100)
  private String destinationName;

  @Column(length = 200)
  private String destinationAddress;

  @Column(nullable = false, precision = 10, scale = COORDINATE_SCALE)
  private BigDecimal destinationLatitude;

  @Column(nullable = false, precision = 10, scale = COORDINATE_SCALE)
  private BigDecimal destinationLongitude;

  @Enumerated(EnumType.STRING)
  @Column(length = 20)
  private PlaceCategory destinationCategory;

  @Column(nullable = false)
  private int arrivalRadiusM;

  @Column(nullable = false)
  private int capacity;

  @Column(nullable = false, length = 20)
  private String inviteCode;

  @Column(length = 12)
  private String memo;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private MeetingStatus status;

  public Meeting(
      User hostUser,
      String title,
      LocalDateTime meetingAt,
      String destinationName,
      String destinationAddress,
      BigDecimal destinationLatitude,
      BigDecimal destinationLongitude,
      PlaceCategory destinationCategory,
      int arrivalRadiusM,
      int capacity,
      String inviteCode,
      String memo) {
    this.hostUser = hostUser;
    this.title = title;
    this.meetingAt = meetingAt;
    this.destinationName = destinationName;
    this.destinationAddress = destinationAddress;
    this.destinationLatitude = destinationLatitude;
    this.destinationLongitude = destinationLongitude;
    this.destinationCategory = destinationCategory;
    this.arrivalRadiusM = arrivalRadiusM;
    this.capacity = capacity;
    this.inviteCode = inviteCode;
    this.memo = memo;
    this.status = MeetingStatus.WAITING;
  }

  public void updateDetails(
      String title,
      LocalDateTime meetingAt,
      String destinationName,
      BigDecimal destinationLatitude,
      BigDecimal destinationLongitude,
      PlaceCategory destinationCategory,
      String memo) {
    if (destinationCategory != null
        || isDestinationChanged(destinationName, destinationLatitude, destinationLongitude)) {
      this.destinationCategory = destinationCategory;
    }
    this.title = title;
    this.meetingAt = meetingAt;
    this.destinationName = destinationName;
    this.destinationLatitude = destinationLatitude;
    this.destinationLongitude = destinationLongitude;
    this.memo = memo;
  }

  private boolean isDestinationChanged(String name, BigDecimal latitude, BigDecimal longitude) {
    return !destinationName.equals(name)
        || !isSameCoordinate(destinationLatitude, latitude)
        || !isSameCoordinate(destinationLongitude, longitude);
  }

  // DB는 소수점 7자리까지만 저장하므로, 같은 좌표를 다시 보내도 바뀐 것으로 보지 않게 자릿수를 맞춘다.
  private static boolean isSameCoordinate(BigDecimal stored, BigDecimal requested) {
    return stored
        .setScale(COORDINATE_SCALE, RoundingMode.HALF_UP)
        .equals(requested.setScale(COORDINATE_SCALE, RoundingMode.HALF_UP));
  }

  public void start() {
    this.status = MeetingStatus.IN_PROGRESS;
  }

  public void revertToWaiting() {
    this.status = MeetingStatus.WAITING;
  }

  public void complete() {
    this.status = MeetingStatus.COMPLETED;
  }

  public void cancel() {
    this.status = MeetingStatus.CANCELED;
  }
}
