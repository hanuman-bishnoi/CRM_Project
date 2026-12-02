package com.agency.crm.sales.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.lead.entity.Lead;
import com.agency.crm.lead.service.LeadService;
import com.agency.crm.sales.dto.SalesDtos.ContactRequest;
import com.agency.crm.sales.dto.SalesDtos.ContactResponse;
import com.agency.crm.sales.dto.SalesDtos.CustomerRequest;
import com.agency.crm.sales.dto.SalesDtos.CustomerResponse;
import com.agency.crm.sales.entity.Contact;
import com.agency.crm.sales.entity.Customer;
import com.agency.crm.sales.entity.Deal;
import com.agency.crm.sales.repository.ContactRepository;
import com.agency.crm.sales.repository.CustomerRepository;
import com.agency.crm.sales.repository.DealRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Customers and their contacts (blueprint module 5). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final ContactRepository contactRepository;
    private final DealRepository dealRepository;
    private final UserRepository userRepository;
    private final LeadService leadService;
    private final DataScopeResolver dataScopeResolver;
    private final AuditService auditService;

    public Page<CustomerResponse> search(String query, String customerType, Long ownerId,
                                         Boolean active, Pageable pageable) {
        Specification<Customer> specification = (root, criteriaQuery, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));
            if (query != null && !query.isBlank()) {
                String like = "%" + query.trim().toLowerCase() + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("name")), like),
                        builder.like(root.get("phone"), like),
                        builder.like(builder.lower(root.get("email")), like),
                        builder.like(builder.lower(root.get("gstin")), like)));
            }
            if (customerType != null && !customerType.isBlank()) {
                predicates.add(builder.equal(root.get("customerType"),
                        Customer.CustomerType.valueOf(customerType.trim().toUpperCase())));
            }
            if (ownerId != null) {
                dataScopeResolver.assertCanAccessOwner(ownerId);
                predicates.add(builder.equal(root.get("ownerId"), ownerId));
            } else {
                dataScopeResolver.visibleUserIds().ifPresent(ids -> predicates.add(ids.isEmpty()
                        ? builder.disjunction()
                        : builder.or(root.get("ownerId").in(ids), builder.isNull(root.get("ownerId")))));
            }
            if (active != null) {
                predicates.add(builder.equal(root.get("active"), active));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        return customerRepository.findAll(specification, pageable).map(this::toResponse);
    }

    public Customer getEntity(Long id) {
        return customerRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Customer", id));
    }

    public CustomerResponse get(Long id) {
        Customer customer = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(customer.getOwnerId());
        return toResponse(customer);
    }

    @Transactional
    public CustomerResponse create(CustomerRequest request) {
        customerRepository.findByPhoneAndDeletedAtIsNull(request.phone().trim())
                .ifPresent(existing -> {
                    throw new DuplicateException("A customer with this phone already exists: "
                            + existing.getName(), "phone", request.phone(), existing.getId());
                });

        Customer customer = new Customer();
        apply(customer, request);
        if (customer.getOwnerId() == null) {
            customer.setOwnerId(SecurityUtils.currentUserId());
        }
        Customer saved = customerRepository.save(customer);

        auditService.record("Customer", saved.getId(), AuditLog.Action.CREATE,
                "Created customer " + saved.getName());
        return toResponse(saved);
    }

    @Transactional
    public CustomerResponse update(Long id, CustomerRequest request) {
        Customer customer = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(customer.getOwnerId());

        if (!customer.getPhone().equals(request.phone().trim())) {
            customerRepository.findByPhoneAndDeletedAtIsNull(request.phone().trim())
                    .filter(other -> !other.getId().equals(id))
                    .ifPresent(other -> {
                        throw new DuplicateException("Another customer already uses this phone",
                                "phone", request.phone(), other.getId());
                    });
        }
        apply(customer, request);
        Customer saved = customerRepository.save(customer);
        auditService.record("Customer", id, AuditLog.Action.UPDATE, "Updated customer " + saved.getName());
        return toResponse(saved);
    }

    /** Lead to customer conversion for the sales flow. */
    @Transactional
    public CustomerResponse convertFromLead(Long leadId) {
        Lead lead = leadService.getEntity(leadId);
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());

        Optional<Customer> existing = customerRepository.findByLeadIdAndDeletedAtIsNull(leadId);
        if (existing.isPresent()) {
            return toResponse(existing.get());
        }
        customerRepository.findByPhoneAndDeletedAtIsNull(lead.getPhone()).ifPresent(customer -> {
            throw new DuplicateException("A customer with this phone already exists: "
                    + customer.getName(), "phone", lead.getPhone(), customer.getId());
        });

        Customer customer = new Customer();
        customer.setName(lead.getName());
        customer.setPhone(lead.getPhone());
        customer.setAltPhone(lead.getAltPhone());
        customer.setEmail(lead.getEmail());
        customer.setCity(lead.getCity());
        customer.setState(lead.getState());
        customer.setPincode(lead.getPincode());
        customer.setBillingAddress(lead.getAddress());
        customer.setOwnerId(lead.getAssignedTo() != null ? lead.getAssignedTo()
                : SecurityUtils.currentUserId());
        customer.setBranchId(lead.getBranchId());
        customer.setLeadId(leadId);
        Customer saved = customerRepository.save(customer);

        leadService.markConverted(leadId, null, saved.getId(), "Converted to customer " + saved.getName());
        return toResponse(saved);
    }

    @Transactional
    public void softDelete(Long id) {
        Customer customer = getEntity(id);
        long openDeals = dealRepository.findByCustomerIdAndDeletedAtIsNullOrderByCreatedAtDesc(id)
                .stream().filter(Deal::isOpen).count();
        if (openDeals > 0) {
            throw new BusinessRuleException("CUSTOMER_HAS_OPEN_DEALS",
                    openDeals + " open deal(s) belong to this customer. Close them first.");
        }
        customer.softDelete();
        customerRepository.save(customer);
        auditService.record("Customer", id, AuditLog.Action.DELETE, "Deleted customer " + customer.getName());
    }

    // ------------------------------------------------------------- contacts

    public List<ContactResponse> contacts(Long customerId) {
        getEntity(customerId);
        return contactRepository
                .findByCustomerIdAndDeletedAtIsNullOrderByPrimaryContactDescNameAsc(customerId)
                .stream().map(this::toContactResponse).toList();
    }

    @Transactional
    public ContactResponse addContact(Long customerId, ContactRequest request) {
        getEntity(customerId);
        Contact contact = new Contact();
        contact.setCustomerId(customerId);
        applyContact(contact, request);

        boolean first = contactRepository
                .findByCustomerIdAndDeletedAtIsNullOrderByPrimaryContactDescNameAsc(customerId).isEmpty();
        if (request.primaryContact() || first) {
            contactRepository.clearPrimary(customerId);
            contact.setPrimaryContact(true);
        }
        return toContactResponse(contactRepository.save(contact));
    }

    @Transactional
    public ContactResponse updateContact(Long contactId, ContactRequest request) {
        Contact contact = contactRepository.findByIdAndDeletedAtIsNull(contactId)
                .orElseThrow(() -> new NotFoundException("Contact", contactId));
        applyContact(contact, request);
        if (request.primaryContact()) {
            contactRepository.clearPrimary(contact.getCustomerId());
            contact.setPrimaryContact(true);
        }
        return toContactResponse(contactRepository.save(contact));
    }

    @Transactional
    public void deleteContact(Long contactId) {
        Contact contact = contactRepository.findByIdAndDeletedAtIsNull(contactId)
                .orElseThrow(() -> new NotFoundException("Contact", contactId));
        contact.softDelete();
        contactRepository.save(contact);
    }

    // -------------------------------------------------------------- helpers

    private void apply(Customer customer, CustomerRequest request) {
        customer.setName(request.name().trim());
        customer.setCustomerType(request.customerType() == null || request.customerType().isBlank()
                ? Customer.CustomerType.INDIVIDUAL
                : Customer.CustomerType.valueOf(request.customerType().trim().toUpperCase()));
        customer.setPhone(request.phone().trim());
        customer.setAltPhone(blankToNull(request.altPhone()));
        customer.setEmail(blankToNull(request.email()));
        customer.setGstin(blankToNull(request.gstin()));
        customer.setPan(blankToNull(request.pan()));
        customer.setDrugLicenseNo(request.drugLicenseNo());
        customer.setBillingAddress(request.billingAddress());
        customer.setShippingAddress(request.shippingAddress());
        customer.setCity(request.city());
        customer.setState(request.state());
        customer.setStateCode(blankToNull(request.stateCode()));
        customer.setPincode(blankToNull(request.pincode()));
        customer.setCreditLimit(request.creditLimit() == null ? BigDecimal.ZERO : request.creditLimit());
        customer.setCreditDays(request.creditDays());
        customer.setOwnerId(request.ownerId());
        customer.setBranchId(request.branchId());
        customer.setLeadId(request.leadId());
        customer.setActive(request.active());
    }

    private void applyContact(Contact contact, ContactRequest request) {
        contact.setName(request.name().trim());
        contact.setDesignation(request.designation());
        contact.setPhone(blankToNull(request.phone()));
        contact.setEmail(blankToNull(request.email()));
        contact.setNotes(request.notes());
    }

    private CustomerResponse toResponse(Customer customer) {
        List<Deal> deals = dealRepository
                .findByCustomerIdAndDeletedAtIsNullOrderByCreatedAtDesc(customer.getId());
        List<Deal> open = deals.stream().filter(Deal::isOpen).toList();
        BigDecimal openValue = open.stream().map(Deal::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);

        return new CustomerResponse(customer.getId(), customer.getName(),
                customer.getCustomerType().name(), customer.getPhone(), customer.getAltPhone(),
                customer.getEmail(), customer.getGstin(), customer.getPan(),
                customer.getDrugLicenseNo(), customer.getBillingAddress(), customer.getShippingAddress(),
                customer.getCity(), customer.getState(), customer.getStateCode(), customer.getPincode(),
                customer.getCreditLimit(), customer.getCreditDays(), customer.getOwnerId(),
                userName(customer.getOwnerId()), customer.getBranchId(), customer.getLeadId(),
                customer.isActive(), open.size(), openValue, customer.getCreatedAt());
    }

    private ContactResponse toContactResponse(Contact contact) {
        return new ContactResponse(contact.getId(), contact.getCustomerId(), contact.getName(),
                contact.getDesignation(), contact.getPhone(), contact.getEmail(),
                contact.isPrimaryContact(), contact.getNotes());
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private String blankToNull(String value) {
        return Optional.ofNullable(value).map(String::trim).filter(text -> !text.isEmpty()).orElse(null);
    }
}
