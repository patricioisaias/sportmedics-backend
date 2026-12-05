package cl.sportmedics.config;

import cl.sportmedics.attendance.repository.AttendanceRepository;
import cl.sportmedics.daily_pass.entity.DailyPassPlan;
import cl.sportmedics.daily_pass.repository.DailyPassPlanRepository;
import cl.sportmedics.expense.repository.ExpenseRepository;
import cl.sportmedics.membership.entity.Membership;
import cl.sportmedics.membership.entity.MembershipPlan;
import cl.sportmedics.membership.repository.MembershipPlanRepository;
import cl.sportmedics.membership.repository.MembershipRepository;
import cl.sportmedics.payment.repository.PaymentRepository;
import cl.sportmedics.student.entity.Student;
import cl.sportmedics.student.repository.StudentRepository;
import cl.sportmedics.user.entity.User;
import cl.sportmedics.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DemoDataSeederTest {

    private static final ZoneId ZONE = ZoneId.of("America/Santiago");

    @Mock
    private UserRepository userRepository;
    @Mock
    private StudentRepository studentRepository;
    @Mock
    private MembershipPlanRepository membershipPlanRepository;
    @Mock
    private DailyPassPlanRepository dailyPassPlanRepository;
    @Mock
    private MembershipRepository membershipRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private AttendanceRepository attendanceRepository;

    private DemoDataSeeder seeder;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(LocalDate.of(2026, 12, 5).atStartOfDay(ZONE).toInstant(), ZONE);
        seeder = new DemoDataSeeder(
                userRepository,
                studentRepository,
                membershipPlanRepository,
                dailyPassPlanRepository,
                membershipRepository,
                paymentRepository,
                expenseRepository,
                attendanceRepository,
                new BCryptPasswordEncoder(),
                clock,
                "Demo1234!"
        );
    }

    @Test
    void seedsCompleteDatasetWhenDatabaseIsEmpty() {
        when(userRepository.findByUsername(anyString())).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(studentRepository.count()).thenReturn(0L);
        when(membershipPlanRepository.count()).thenReturn(0L);
        when(membershipPlanRepository.save(any(MembershipPlan.class))).thenAnswer(inv -> inv.getArgument(0));
        when(dailyPassPlanRepository.save(any(DailyPassPlan.class))).thenAnswer(inv -> inv.getArgument(0));
        when(studentRepository.save(any(Student.class))).thenAnswer(inv -> inv.getArgument(0));
        when(membershipRepository.save(any(Membership.class))).thenAnswer(inv -> inv.getArgument(0));

        seeder.run(new DefaultApplicationArguments());

        verify(userRepository, times(3)).save(any(User.class));
        verify(membershipPlanRepository, times(3)).save(any(MembershipPlan.class));
        verify(dailyPassPlanRepository, times(2)).save(any(DailyPassPlan.class));
        verify(studentRepository, times(14)).save(any(Student.class));
        verify(membershipRepository, times(11)).save(any(Membership.class));
        verify(paymentRepository, times(14)).save(any());
        verify(expenseRepository, times(5)).save(any());
        verify(attendanceRepository, times(6)).save(any());
    }

    @Test
    void skipsDomainSeedingWhenStudentsAlreadyExist() {
        when(userRepository.findByUsername(anyString())).thenReturn(Optional.of(new User()));
        when(studentRepository.count()).thenReturn(5L);

        seeder.run(new DefaultApplicationArguments());

        verify(studentRepository, never()).save(any());
        verify(membershipPlanRepository, never()).save(any());
        verify(paymentRepository, never()).save(any());
    }
}
