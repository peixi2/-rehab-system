package com.rehab.system.service;

import com.rehab.system.common.BusinessException;
import com.rehab.system.dto.PatientRequest;
import com.rehab.system.entity.Bed;
import com.rehab.system.entity.Doctor;
import com.rehab.system.entity.Patient;
import com.rehab.system.entity.TreatmentRecord;
import com.rehab.system.repository.AssessmentRecordRepository;
import com.rehab.system.repository.BedRepository;
import com.rehab.system.repository.DoctorRepository;
import com.rehab.system.repository.PatientRepository;
import com.rehab.system.repository.TreatmentRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PatientService {

    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final BedRepository bedRepository;
    private final AssessmentRecordRepository assessmentRecordRepository;
    private final TreatmentRecordRepository treatmentRecordRepository;

    public List<Patient> list() {
        return patientRepository.findAll();
    }

    public Patient get(Long id) {
        return patientRepository.findById(id)
                .orElseThrow(() -> new BusinessException("病人不存在"));
    }

    @Transactional
    public Patient create(PatientRequest request) {
        Patient patient = new Patient();
        applyRequest(patient, request);
        return patientRepository.save(patient);
    }

    @Transactional
    public Patient update(Long id, PatientRequest request) {
        Patient patient = get(id);
        applyRequest(patient, request);
        return patientRepository.save(patient);
    }

    @Transactional
    public void delete(Long id) {
        Patient patient = get(id);
        if (patient.getBed() != null) {
            patient.getBed().setStatus(Bed.STATUS_FREE);
        }
        assessmentRecordRepository.deleteByPatientId(id);
        treatmentRecordRepository.deleteByPatientId(id);
        patientRepository.delete(patient);
    }

    /**
     * 办理出院归档：
     * 1) 患者置为「已出院」并记录出院日期；
     * 2) 释放床位并把床位置为「待消毒」，等待完成消毒后转回「空闲」；
     * 3) 评估记录、治疗记录不删除，通过患者关联形成归档视图。
     * 存在「进行中」的治疗记录时拒绝出院，需先完成或取消。
     */
    @Transactional
    public Patient discharge(Long id, LocalDate dischargeDate) {
        Patient patient = get(id);
        if (patient.isDischarged()) {
            throw new BusinessException("患者已出院，无需重复办理");
        }
        if (treatmentRecordRepository.existsByPatientIdAndStatus(id, TreatmentRecord.STATUS_ONGOING)) {
            throw new BusinessException("存在进行中的治疗记录，请先完成或取消后再办理出院");
        }
        patient.setStatus(Patient.STATUS_DISCHARGED);
        patient.setDischargeDate(dischargeDate == null ? LocalDate.now() : dischargeDate);
        Bed bed = patient.getBed();
        if (bed != null) {
            bed.setStatus(Bed.STATUS_CLEANING);
            bedRepository.save(bed);
            patient.setBed(null);
        }
        return patientRepository.save(patient);
    }

    private void applyRequest(Patient patient, PatientRequest request) {
        patient.setName(request.getName());
        patient.setGender(request.getGender());
        patient.setAge(request.getAge());
        patient.setPhone(request.getPhone());
        patient.setDiagnosis(request.getDiagnosis());
        patient.setAdmissionDate(request.getAdmissionDate());

        if (request.getDoctorId() == null) {
            patient.setDoctor(null);
        } else if (patient.getDoctor() == null || !patient.getDoctor().getId().equals(request.getDoctorId())) {
            Doctor doctor = doctorRepository.findById(request.getDoctorId())
                    .orElseThrow(() -> new BusinessException("医生不存在"));
            patient.setDoctor(doctor);
        }

        applyBed(patient, request.getBedId());
    }

    private void applyBed(Patient patient, Long bedId) {
        if (bedId == null) {
            if (patient.getBed() != null) {
                patient.getBed().setStatus(Bed.STATUS_FREE);
                patient.setBed(null);
            }
            return;
        }
        if (patient.isDischarged()) {
            throw new BusinessException("该患者已出院，不能再分配床位");
        }
        if (patient.getBed() != null && patient.getBed().getId().equals(bedId)) {
            return;
        }
        Bed bed = bedRepository.findById(bedId)
                .orElseThrow(() -> new BusinessException("床位不存在"));
        if (!Bed.STATUS_FREE.equals(bed.getStatus())) {
            throw new BusinessException("床位 " + bed.getBedNo() + " 当前为「" + bed.getStatus() + "」，无法分配");
        }
        if (patient.getBed() != null) {
            patient.getBed().setStatus(Bed.STATUS_FREE);
        }
        bed.setStatus(Bed.STATUS_OCCUPIED);
        patient.setBed(bed);
    }
}
