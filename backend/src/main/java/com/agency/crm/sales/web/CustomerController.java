package com.agency.crm.sales.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.sales.dto.SalesDtos.ContactRequest;
import com.agency.crm.sales.dto.SalesDtos.ContactResponse;
import com.agency.crm.sales.dto.SalesDtos.CustomerRequest;
import com.agency.crm.sales.dto.SalesDtos.CustomerResponse;
import com.agency.crm.sales.service.CustomerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/customers")
@RequiredArgsConstructor
@Tag(name = "Customers", description = "Customers and contacts")
public class CustomerController {

    private final CustomerService customerService;

    @GetMapping
    @PreAuthorize("hasAuthority('CUSTOMER_VIEW')")
    public PageResponse<CustomerResponse> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String customerType,
            @RequestParam(required = false) Long ownerId,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 25, sort = "name", direction = Sort.Direction.ASC) Pageable pageable) {
        return PageResponse.of(customerService.search(query, customerType, ownerId, active, pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_VIEW')")
    public CustomerResponse get(@PathVariable Long id) {
        return customerService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CUSTOMER_CREATE')")
    public CustomerResponse create(@Valid @RequestBody CustomerRequest request) {
        return customerService.create(request);
    }

    @PostMapping("/from-lead/{leadId}")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAD_CONVERT')")
    @Operation(summary = "Convert a lead into a customer")
    public CustomerResponse fromLead(@PathVariable Long leadId) {
        return customerService.convertFromLead(leadId);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_EDIT')")
    public CustomerResponse update(@PathVariable Long id, @Valid @RequestBody CustomerRequest request) {
        return customerService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_DELETE')")
    public ActionResponse delete(@PathVariable Long id) {
        customerService.softDelete(id);
        return ActionResponse.ok("Customer deleted");
    }

    @GetMapping("/{id}/contacts")
    @PreAuthorize("hasAuthority('CUSTOMER_VIEW')")
    public List<ContactResponse> contacts(@PathVariable Long id) {
        return customerService.contacts(id);
    }

    @PostMapping("/{id}/contacts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CUSTOMER_EDIT')")
    public ContactResponse addContact(@PathVariable Long id, @Valid @RequestBody ContactRequest request) {
        return customerService.addContact(id, request);
    }

    @PutMapping("/contacts/{contactId}")
    @PreAuthorize("hasAuthority('CUSTOMER_EDIT')")
    public ContactResponse updateContact(@PathVariable Long contactId,
                                         @Valid @RequestBody ContactRequest request) {
        return customerService.updateContact(contactId, request);
    }

    @DeleteMapping("/contacts/{contactId}")
    @PreAuthorize("hasAuthority('CUSTOMER_EDIT')")
    public ActionResponse deleteContact(@PathVariable Long contactId) {
        customerService.deleteContact(contactId);
        return ActionResponse.ok("Contact removed");
    }
}
