package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.WorkoutScheduleCacheDao
import com.nyamnyam.core.database.WorkoutScheduleCacheEntity
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.scheduleToday
import com.nyamnyam.feature.workout.data.model.scheduleWindow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

/**
 * [WorkoutScheduleRepository] 구현. 사본 한 행에 계약 `WorkoutScheduleResponse`의 네 값과 받은 회원 ID를 둔다(플랜 S15P31E101-119 결정 1, 리뷰 A).
 * 로그아웃 상태(현재 회원 ID 없음)에서는 아무것도 보이지 않고 받지도 않는다.
 *
 * 앱 전체에 하나다(Singleton). 운동 홈 진입과 일정 화면의 갱신이 겹칠 때, 먼저 시작해 늦게 도착한 응답이 그 뒤에 시작한 갱신의
 * 결과(예: 다른 기기에서 생긴 완료 연결)를 덮지 않도록 요청 순번으로 늦은 응답을 버린다(리뷰 B, D48). 네트워크 요청은 줄 세우지 않는다.
 */
class DefaultWorkoutScheduleRepository internal constructor(
    private val service: WorkoutService,
    private val dao: WorkoutScheduleCacheDao,
    private val currentMember: CurrentMemberIdProvider,
    private val clock: Clock,
) : WorkoutScheduleRepository {
    @Inject
    constructor(
        service: WorkoutService,
        dao: WorkoutScheduleCacheDao,
        currentMember: CurrentMemberIdProvider,
    ) : this(service, dao, currentMember, Clock.systemUTC())

    /** 갱신을 시작할 때마다 올린다 */
    private val requestSeq = AtomicLong()

    /** 사본에 반영한 가장 최근 요청의 순번. [applyLock] 안에서만 읽고 쓴다 */
    private var appliedSeq = 0L
    private val applyLock = Mutex()

    override suspend fun getSchedules(
        from: LocalDate,
        to: LocalDate,
    ): List<WorkoutSchedule> {
        val memberId = currentMember.currentMemberId() ?: return emptyList()
        return dao.getBetween(memberId, from.toString(), to.toString()).map { it.toSchedule() }
    }

    override suspend fun getSchedule(id: Long): WorkoutSchedule? {
        val memberId = currentMember.currentMemberId() ?: return null
        return dao.getById(memberId, id)?.toSchedule()
    }

    override suspend fun refreshSchedules() {
        val memberId = currentMember.currentMemberId() ?: return
        val seq = requestSeq.incrementAndGet()
        val window = scheduleWindow(clock.scheduleToday())
        val items = apiCall({ service.listSchedules(window.start.toString(), window.endInclusive.toString()) }) { it.data }.items
        if (items.distinctBy { it.id }.size != items.size) {
            throw ApiException(status = null, code = ApiException.UNKNOWN, message = "같은 일정이 두 번 왔다")
        }
        val entities =
            items.map {
                // 계약의 날짜는 문자열로 생성된다. 읽을 수 없는 날짜가 하나라도 있으면 사본을 바꾸지 않는다
                val date =
                    runCatching { LocalDate.parse(it.scheduledDate) }.getOrNull()
                        ?: throw ApiException(status = null, code = ApiException.UNKNOWN, message = "예정일을 읽을 수 없다")
                WorkoutScheduleCacheEntity(
                    id = it.id,
                    memberId = memberId,
                    routineId = it.routineId,
                    scheduledDate = date.toString(),
                    completedSessionId = it.completedSessionId,
                )
            }
        applyLock.withLock {
            // 뒤에 시작한 갱신이 이미 반영됐으면 이 응답은 낡았다. 버린다
            if (seq < appliedSeq) return
            dao.replaceAll(entities)
            appliedSeq = seq
        }
    }

    private fun WorkoutScheduleCacheEntity.toSchedule() =
        WorkoutSchedule(
            id = id,
            routineId = routineId,
            scheduledDate = LocalDate.parse(scheduledDate),
            completedOnServer = completedSessionId != null,
        )
}
