package ca.intelliware.ihtsdo.mlds.web.rest;

import ca.intelliware.ihtsdo.mlds.domain.File;
import ca.intelliware.ihtsdo.mlds.domain.Member;
import ca.intelliware.ihtsdo.mlds.repository.BlobHelper;
import ca.intelliware.ihtsdo.mlds.repository.FileRepository;
import ca.intelliware.ihtsdo.mlds.repository.MemberRepository;
import ca.intelliware.ihtsdo.mlds.security.AuthoritiesConstants;
import ca.intelliware.ihtsdo.mlds.security.ihtsdo.CurrentSecurityContext;
import ca.intelliware.ihtsdo.mlds.service.AuditEventService;
import ca.intelliware.ihtsdo.mlds.web.SessionService;
import ca.intelliware.ihtsdo.mlds.web.rest.dto.AutoDeactivationMemberDTO;
import ca.intelliware.ihtsdo.mlds.web.rest.dto.MemberDTO;
import com.codahale.metrics.annotation.Timed;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.transaction.Transactional;
import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.sql.Blob;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


@RestController
public class MemberResource {
    private static final String EVENT_MEMBER_ACTIVE_UPDATED = "MEMBER_ACTIVE_UPDATED";

    private final Logger log = LoggerFactory.getLogger(MemberResource.class);

    @Resource
    MemberRepository memberRepository;
    @Resource
    FileRepository fileRepository;
    @Resource
    SessionService sessionService;
    @Resource
    BlobHelper blobHelper;
    @Resource
    EntityManager entityManager;
    @Resource
    CurrentSecurityContext currentSecurityContext;
    @Resource
    AuditEventService auditEventService;

    @RequestMapping(value = Routes.MEMBERS,
            method = RequestMethod.GET,
            produces = "application/json")
    @PermitAll
    @Transactional
    @Timed
    public List<MemberDTO> getMembers() {
        List<MemberDTO> memberDTOs = new ArrayList<MemberDTO>();

        for (Member member : memberRepository.findAll()) {
            memberDTOs.add(new MemberDTO(member));
        }
        return memberDTOs;
    }

    @RequestMapping(value = Routes.MEMBER_LICENSE,
            method = RequestMethod.GET)
    @PermitAll
    @Transactional
    @Timed
    public ResponseEntity<org.springframework.core.io.Resource> getMemberLicense(@PathVariable String memberKey, HttpServletRequest request) throws SQLException, IOException {
        File license = memberRepository.findOneByKey(memberKey).getLicense();

        return downloadFile(request, license);
    }

    private ResponseEntity<org.springframework.core.io.Resource> downloadFile(HttpServletRequest request, File file) throws SQLException, IOException {
        if (file == null) {
            return new ResponseEntity<>(HttpStatus.NO_CONTENT);
        } else if (file.getLastUpdated() != null) {
            long ifModifiedSince = request.getDateHeader("If-Modified-Since");
            long lastUpdatedSecondsFloor = file.getLastUpdated().toEpochMilli() / 1000 * 1000;

            if (ifModifiedSince != -1 && lastUpdatedSecondsFloor <= ifModifiedSince) {
                return new ResponseEntity<>(HttpStatus.NOT_MODIFIED);
            }
        }

        HttpHeaders httpHeaders = new HttpHeaders();
        httpHeaders.setContentType(MediaType.valueOf(file.getMimetype()));
        httpHeaders.setContentLength(file.getContent().length());
        httpHeaders.setContentDispositionFormData("file", file.getFilename());
        if (file.getLastUpdated() != null) {
            httpHeaders.setLastModified(file.getLastUpdated().toEpochMilli());
        }

        byte[] byteArray = IOUtils.toByteArray(file.getContent().getBinaryStream());
        org.springframework.core.io.Resource contents = new ByteArrayResource(byteArray);
        return new ResponseEntity<org.springframework.core.io.Resource>(contents, httpHeaders, HttpStatus.OK);
    }

    @RequestMapping(value = Routes.MEMBER_LICENSE,
            method = RequestMethod.POST,
            headers = "content-type=multipart/*",
            produces = "application/json")
    @RolesAllowed({AuthoritiesConstants.STAFF, AuthoritiesConstants.ADMIN})
    @Transactional
    @Timed
    public ResponseEntity<MemberDTO> updateMemberLicense(@PathVariable String memberKey, @RequestParam(value = "file", required = false) MultipartFile multipartFile, @RequestParam("licenseName") String licenseName, @RequestParam("licenseVersion") String licenseVersion) throws IOException {
        Member member = memberRepository.findOneByKey(memberKey);

        if (multipartFile != null && !multipartFile.isEmpty()) {
            File licenseFile = updateFile(multipartFile, member.getLicense());
            member.setLicense(licenseFile);
        }

        member.setLicenseName(licenseName);
        member.setLicenseVersion(licenseVersion);

        memberRepository.save(member);

        return new ResponseEntity<MemberDTO>(new MemberDTO(member), HttpStatus.OK);
    }

    @RequestMapping(value = Routes.MEMBER_LOGO,
            method = RequestMethod.GET)
    @PermitAll
    @Transactional
    @Timed
    public ResponseEntity<org.springframework.core.io.Resource> getMemberLogo(@PathVariable String memberKey, HttpServletRequest request) throws SQLException, IOException {
        File logo = memberRepository.findOneByKey(memberKey).getLogo();

        return downloadFile(request, logo);
    }

    @RequestMapping(value = Routes.MEMBER_BRAND,
            method = RequestMethod.POST,
            headers = "content-type=multipart/*",
            produces = "application/json")
    @RolesAllowed({AuthoritiesConstants.STAFF, AuthoritiesConstants.ADMIN})
    @Transactional
    @Timed
    public ResponseEntity<MemberDTO> updateMemberBrand(@PathVariable String memberKey, @RequestParam(value = "file", required = false) MultipartFile multipartFile, @RequestParam("name") String name) throws IOException {
        Member member = memberRepository.findOneByKey(memberKey);

        if (multipartFile != null && !multipartFile.isEmpty()) {
            File licenseFile = updateFile(multipartFile, member.getLogo());
            member.setLogo(licenseFile);
        }

        member.setName(name);

        memberRepository.save(member);

        return new ResponseEntity<MemberDTO>(new MemberDTO(member), HttpStatus.OK);
    }

    private File updateFile(MultipartFile multipartFile, File existingFile) throws IOException {
        File newFile = new File();

        if (existingFile != null) {
            entityManager.detach(existingFile);
        }

        Blob blob = blobHelper.createBlobFrom(multipartFile);
        newFile.setContent(blob);
        newFile.setCreator(sessionService.getUsernameOrNull());
        newFile.setFilename(multipartFile.getOriginalFilename());
        newFile.setMimetype(multipartFile.getContentType());
        newFile.setLastUpdated(Instant.now());

        fileRepository.save(newFile);
        return newFile;
    }

    @RequestMapping(value = Routes.MEMBER_NOTIFICATIONS,
            method = RequestMethod.PUT,
            produces = "application/json")
    @RolesAllowed({AuthoritiesConstants.STAFF, AuthoritiesConstants.ADMIN})
    @Transactional
    @Timed
    public ResponseEntity<MemberDTO> updateMemberNotifications(@PathVariable String memberKey, @RequestBody MemberDTO body) throws IOException {
        Member member = memberRepository.findOneByKey(memberKey);

        member.setStaffNotificationEmail(body.getStaffNotificationEmail());

        memberRepository.save(member);

        return new ResponseEntity<MemberDTO>(new MemberDTO(member), HttpStatus.OK);
    }

    @RequestMapping(value = Routes.MEMBER,
            method = RequestMethod.PUT,
            produces = "application/json")
    @RolesAllowed({AuthoritiesConstants.STAFF, AuthoritiesConstants.ADMIN})
    @Transactional
    @Timed
    public ResponseEntity<MemberDTO> updateMember(@PathVariable String memberKey, @RequestBody MemberDTO body) throws IOException {
        Member member = memberRepository.findOneByKey(memberKey);
        if (member == null) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
        }

        member.setPromotePackages(body.getPromotePackages());
        member.setStaffNotificationEmail(body.getStaffNotificationEmail());
        member.setLanguage(body.getLanguage());
        member.setFooterActive(body.getFooterActive());
        memberRepository.save(member);

        return new ResponseEntity<MemberDTO>(new MemberDTO(member), HttpStatus.OK);
    }

    @RequestMapping(value = Routes.MEMBER_FEED_URL, method = RequestMethod.PUT, produces = "application/json")
    @RolesAllowed({AuthoritiesConstants.STAFF, AuthoritiesConstants.ADMIN})
    @Transactional
    @Timed
    public ResponseEntity<Object> updateMemberFeedURL(@PathVariable String memberKey, @RequestBody MemberDTO body) throws IOException {
        Member member = memberRepository.findOneByKey(memberKey);

        if (member == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Member not found for key: " + memberKey);
        }

        member.setContactEmail(body.getContactEmail());
        member.setMemberOrgURL(body.getMemberOrgURL());
        member.setMemberOrgName(body.getMemberOrgName());
        memberRepository.save(member);
        return new ResponseEntity<>(new MemberDTO(member), HttpStatus.OK);
    }
    @GetMapping(value = Routes.MEMBER_AUTO_DEACTIVATION, produces = "application/json")
    @RolesAllowed({AuthoritiesConstants.STAFF, AuthoritiesConstants.ADMIN})
    @Transactional
    @Timed
    public ResponseEntity<AutoDeactivationMemberDTO> getAutoDeactivationMemberDeatils(@PathVariable String memberKey){
        Member member=memberRepository.findOneByKey(memberKey);
        if (member == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(null);
        }
        AutoDeactivationMemberDTO deactivationMemberDTO=new AutoDeactivationMemberDTO();
        deactivationMemberDTO.setUsageReports(member.getUsageReports());
        deactivationMemberDTO.setPendingApplications(member.getPendingApplication());
        deactivationMemberDTO.setInvoicesPending(member.getInvoicesPending());
        return new ResponseEntity<>((deactivationMemberDTO), HttpStatus.OK);
    }

    @PutMapping(value = Routes.POST_MEMBER_AUTO_DEACTIVATION,produces = "application/json")
    @RolesAllowed({AuthoritiesConstants.STAFF, AuthoritiesConstants.ADMIN})
    @Transactional
    @Timed
    public ResponseEntity<String> postAutoDeactivationMemberDetails(
        @PathVariable String memberKey,
        @RequestBody AutoDeactivationMemberDTO autoDeactivationDTO) {

        Member member = memberRepository.findOneByKey(memberKey);
        if (member == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Member not found");
        }

        member.setInvoicesPending(autoDeactivationDTO.getInvoicesPending());
        member.setUsageReports(autoDeactivationDTO.getUsageReports());
        member.setPendingApplication(autoDeactivationDTO.getPendingApplications());

        memberRepository.save(member);
        return ResponseEntity.ok(Map.of("message", "Data Saved Successfully").toString());

    }

    @PutMapping(value = Routes.MEMBERLANGUAGEANDFOOTER,
        produces = "application/json")
    @RolesAllowed({AuthoritiesConstants.STAFF, AuthoritiesConstants.ADMIN})
    @Transactional
    @Timed
    public ResponseEntity<MemberDTO> updateMemberLanguageAndFooter(@PathVariable String memberKey, @RequestBody MemberDTO body)  {
        Member member = memberRepository.findOneByKey(memberKey);
        if (member == null) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
        }

        member.setLanguage(body.getLanguage());
        member.setFooterActive(body.getFooterActive());
        memberRepository.save(member);

        return new ResponseEntity<>(new MemberDTO(member), HttpStatus.OK);
    }

    @PutMapping(value = Routes.UPDATE_MEMBER_ACTIVE,
        produces = "application/json")
    @RolesAllowed({AuthoritiesConstants.STAFF, AuthoritiesConstants.ADMIN})
    @Timed
    @Transactional
    public ResponseEntity<Member> updateMemberActive(
        @PathVariable String memberKey,
        @RequestParam Boolean memberActive) {

        Member member = memberRepository.findOneByKey(memberKey);
        if (member == null) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
        }
        if (!currentSecurityContext.isAdmin() && !currentSecurityContext.isStaffFor(member)) {
            return new ResponseEntity<>(HttpStatus.FORBIDDEN);
        }

        member.setMemberActive(memberActive);
        memberRepository.save(member);

        Map<String, String> auditData = new HashMap<>();
        auditData.put("member.key", member.getKey());
        auditData.put("member.active", String.valueOf(memberActive));
        auditData.put("message", "Member " + member.getKey() + " active status set to " + memberActive);
        auditEventService.logAuditableEvent(EVENT_MEMBER_ACTIVE_UPDATED, auditData);

        return ResponseEntity.ok(member);
    }
}
