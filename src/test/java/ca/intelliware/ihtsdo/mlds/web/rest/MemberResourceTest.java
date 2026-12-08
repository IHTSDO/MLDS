package ca.intelliware.ihtsdo.mlds.web.rest;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.junit.Assert.assertThat;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;

import ca.intelliware.ihtsdo.mlds.web.rest.dto.AutoDeactivationMemberDTO;
import org.hamcrest.Matchers;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ca.intelliware.ihtsdo.mlds.domain.Member;
import ca.intelliware.ihtsdo.mlds.repository.FileRepository;
import ca.intelliware.ihtsdo.mlds.repository.MemberRepository;
import ca.intelliware.ihtsdo.mlds.security.ihtsdo.CurrentSecurityContext;
import ca.intelliware.ihtsdo.mlds.service.AuditEventService;
import ca.intelliware.ihtsdo.mlds.web.SessionService;

public class MemberResourceTest {

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private FileRepository fileRepository;

    @Mock
    private SessionService sessionService;

    @Mock
    private CurrentSecurityContext currentSecurityContext;

    @Mock
    private AuditEventService auditEventService;

    private MockMvc restUserMockMvc;

    @Before
    public void setup() {
        MockitoAnnotations.initMocks(this);

        MemberResource memberResource = new MemberResource();
        memberResource.memberRepository = memberRepository;
        memberResource.fileRepository = fileRepository;
        memberResource.sessionService = sessionService;
        memberResource.currentSecurityContext = currentSecurityContext;
        memberResource.auditEventService = auditEventService;

        restUserMockMvc = MockMvcBuilders
            .standaloneSetup(memberResource)
            .setMessageConverters(
                new MockMvcJacksonTestSupport()
                    .getConfiguredMessageConverters())
            .build();

        Mockito.when(memberRepository.findAll())
            .thenReturn(Arrays.asList(
                new Member("SE", 1),
                new Member("IHTSDO", 2)));
    }

    @Test
    public void getMembersShouldIncludeAllMembers() throws Exception {
        restUserMockMvc.perform(get(Routes.MEMBERS)
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(
                MediaType.APPLICATION_JSON))
            .andExpect(content().string(
                Matchers.allOf(
                    Matchers.containsString("SE"),
                    Matchers.containsString("IHTSDO"))));
    }

    @Test
    public void getMembersShouldReturnPopulatedDTOs() throws Exception {
        restUserMockMvc.perform(get(Routes.MEMBERS)
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(
                MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$[0].memberId").value(1))
            .andExpect(jsonPath("$[0].key").value("SE"))
            .andExpect(jsonPath("$[1].memberId").value(2))
            .andExpect(jsonPath("$[1].key").value("IHTSDO"));
    }

    @Test
    public void postMembersNotificationsShouldUpdateStaffNotifications()
        throws Exception {

        Member member = new Member("SE", 1L);
        Mockito.when(memberRepository.findOneByKey("SE"))
            .thenReturn(member);

        restUserMockMvc.perform(put(Routes.MEMBER_NOTIFICATIONS, "SE")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ \"staffNotificationEmail\": \"staff@test.com\" }")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk());

        Mockito.verify(memberRepository).save(member);
        assertThat(
            member.getStaffNotificationEmail(),
            equalTo("staff@test.com"));
    }

    @Test
    public void updateMemberShouldFailForUnknownMember() throws Exception {
        restUserMockMvc.perform(put(Routes.MEMBER, "ZZ")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ \"staffNotificationEmail\": \"new@test.com\" }")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isNotFound());

        Mockito.verify(memberRepository, never())
            .save(Mockito.any(Member.class));
    }

    @Test
    public void updateMemberShouldUpdateFields() throws Exception {
        Member member = new Member("SE", 1L);
        member.setStaffNotificationEmail("old@test.com");
        member.setPromotePackages(false);

        Mockito.when(memberRepository.findOneByKey("SE"))
            .thenReturn(member);

        restUserMockMvc.perform(put(Routes.MEMBER, "SE")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ \"promotePackages\": true, "
                    + "\"staffNotificationEmail\": \"new@test.com\" }")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk());

        Mockito.verify(memberRepository).save(member);

        assertThat(
            member.getStaffNotificationEmail(),
            equalTo("new@test.com"));
        assertThat(member.getPromotePackages(), equalTo(true));
    }

    @Test
    public void updateMemberFeedURLShouldUpdateFields() throws Exception {
        Member member = new Member("SE", 1L);
        member.setContactEmail("oldemail@example.com");
        member.setMemberOrgURL("http://old-url.com");
        member.setMemberOrgName("Old Org");

        Mockito.when(memberRepository.findOneByKey("SE"))
            .thenReturn(member);

        restUserMockMvc.perform(put(Routes.MEMBER_FEED_URL, "SE")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ \"contactEmail\": \"newemail@example.com\", "
                    + "\"memberOrgURL\": \"http://new-url.com\", "
                    + "\"memberOrgName\": \"New Org\" }")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk());

        Mockito.verify(memberRepository).save(member);

        assertThat(
            member.getContactEmail(),
            equalTo("newemail@example.com"));
        assertThat(
            member.getMemberOrgURL(),
            equalTo("http://new-url.com"));
        assertThat(
            member.getMemberOrgName(),
            equalTo("New Org"));
    }

    @Test
    public void updateMemberFeedURLShouldReturnNotFoundForUnknownMember()
        throws Exception {

        Mockito.when(memberRepository.findOneByKey("ZZ"))
            .thenReturn(null);

        restUserMockMvc.perform(put(Routes.MEMBER_FEED_URL, "ZZ")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ \"contactEmail\": \"newemail@example.com\", "
                    + "\"memberOrgURL\": \"http://new-url.com\", "
                    + "\"memberOrgName\": \"New Org\" }")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isNotFound());

        Mockito.verify(memberRepository, never())
            .save(Mockito.any(Member.class));
    }

    @Test
    public void postAutoDeactivationMemberDetailsShouldUpdateMember()
        throws Exception {

        String memberKey = "SE";
        Member member = new Member(memberKey, 1L);

        Mockito.when(memberRepository.findOneByKey(memberKey))
            .thenReturn(member);

        AutoDeactivationMemberDTO autoDeactivationDTO =
            new AutoDeactivationMemberDTO();
        autoDeactivationDTO.setInvoicesPending(5);
        autoDeactivationDTO.setUsageReports(3);
        autoDeactivationDTO.setPendingApplications(2);

        restUserMockMvc.perform(
                put(Routes.POST_MEMBER_AUTO_DEACTIVATION, memberKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{ \"invoicesPending\": 5, "
                        + "\"usageReports\": 3, "
                        + "\"pendingApplications\": 2 }")
                    .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(content().string(
                Matchers.containsString("Data Saved Successfully")));

        Mockito.verify(memberRepository).save(member);

        assertThat(member.getInvoicesPending(), equalTo(5));
        assertThat(member.getUsageReports(), equalTo(3));
        assertThat(member.getPendingApplication(), equalTo(2));
    }

    @Test
    public void postAutoDeactivationMemberDetailsShouldReturnNotFoundForUnknownMember()
        throws Exception {

        String memberKey = "ZZ";

        Mockito.when(memberRepository.findOneByKey(memberKey))
            .thenReturn(null);

        restUserMockMvc.perform(
                put(Routes.POST_MEMBER_AUTO_DEACTIVATION, memberKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{ \"invoicesPending\": 5, "
                        + "\"usageReports\": 3, "
                        + "\"pendingApplications\": 2 }")
                    .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isNotFound())
            .andExpect(content().string(
                Matchers.containsString("Member not found")));

        Mockito.verify(memberRepository, never())
            .save(Mockito.any(Member.class));
    }

    @Test
    public void getAutoDeactivationMemberDetailsShouldReturnMemberDetails()
        throws Exception {

        String memberKey = "SE";
        Member member = new Member(memberKey, 1L);
        member.setInvoicesPending(5);
        member.setUsageReports(3);
        member.setPendingApplication(2);

        Mockito.when(memberRepository.findOneByKey(memberKey))
            .thenReturn(member);

        restUserMockMvc.perform(
                get(Routes.MEMBER_AUTO_DEACTIVATION, memberKey)
                    .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(
                MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.pendingApplications").value(2))
            .andExpect(jsonPath("$.usageReports").value(3))
            .andExpect(jsonPath("$.invoicesPending").value(5));
    }

    @Test
    public void getAutoDeactivationMemberDetailsShouldReturnNotFoundForUnknownMember()
        throws Exception {

        String memberKey = "ZZ";

        Mockito.when(memberRepository.findOneByKey(memberKey))
            .thenReturn(null);

        restUserMockMvc.perform(
                get(Routes.MEMBER_AUTO_DEACTIVATION, memberKey)
                    .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isNotFound());

        Mockito.verify(memberRepository).findOneByKey(memberKey);
    }

    @Test
    public void updateMemberActiveShouldAllowAdminForAnyMember() throws Exception {
        String memberKey = "SE";
        Member member = new Member(memberKey, 1L);
        member.setMemberActive(false);

        Mockito.when(memberRepository.findOneByKey(memberKey)).thenReturn(member);
        Mockito.when(currentSecurityContext.isAdmin()).thenReturn(true);

        restUserMockMvc.perform(
                put(Routes.UPDATE_MEMBER_ACTIVE, memberKey)
                    .param("memberActive", "true")
                    .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.key").value(memberKey));

        assertThat(member.getMemberActive(), equalTo(true));
        Mockito.verify(memberRepository).save(member);
        Mockito.verify(auditEventService).logAuditableEvent(
            Mockito.eq("MEMBER_ACTIVE_UPDATED"),
            Mockito.argThat(data ->
                "SE".equals(data.get("member.key")) && "true".equals(data.get("member.active"))));
    }

    @Test
    public void updateMemberActiveShouldAllowStaffForOwnMember() throws Exception {
        String memberKey = "SE";
        Member member = new Member(memberKey, 1L);
        member.setMemberActive(true);

        Mockito.when(memberRepository.findOneByKey(memberKey)).thenReturn(member);
        Mockito.when(currentSecurityContext.isAdmin()).thenReturn(false);
        Mockito.when(currentSecurityContext.isStaffFor(member)).thenReturn(true);

        restUserMockMvc.perform(
                put(Routes.UPDATE_MEMBER_ACTIVE, memberKey)
                    .param("memberActive", "false")
                    .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.key").value(memberKey));

        assertThat(member.getMemberActive(), equalTo(false));
        Mockito.verify(memberRepository).save(member);
        Mockito.verify(auditEventService).logAuditableEvent(
            Mockito.eq("MEMBER_ACTIVE_UPDATED"),
            Mockito.argThat(data ->
                "SE".equals(data.get("member.key")) && "false".equals(data.get("member.active"))));
    }

    @Test
    public void updateMemberActiveShouldForbidStaffForOtherMember() throws Exception {
        String memberKey = "SE";
        Member member = new Member(memberKey, 1L);
        member.setMemberActive(true);

        Mockito.when(memberRepository.findOneByKey(memberKey)).thenReturn(member);
        Mockito.when(currentSecurityContext.isAdmin()).thenReturn(false);
        Mockito.when(currentSecurityContext.isStaffFor(member)).thenReturn(false);

        restUserMockMvc.perform(
                put(Routes.UPDATE_MEMBER_ACTIVE, memberKey)
                    .param("memberActive", "false")
                    .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isForbidden());

        Mockito.verify(memberRepository, never()).save(Mockito.any(Member.class));
    }

    @Test
    public void updateMemberActiveShouldReturnNotFoundForUnknownMember() throws Exception {
        String memberKey = "ZZ";

        Mockito.when(memberRepository.findOneByKey(memberKey)).thenReturn(null);

        restUserMockMvc.perform(
                put(Routes.UPDATE_MEMBER_ACTIVE, memberKey)
                    .param("memberActive", "true")
                    .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isNotFound());

        Mockito.verify(memberRepository, never()).save(Mockito.any(Member.class));
    }
}
