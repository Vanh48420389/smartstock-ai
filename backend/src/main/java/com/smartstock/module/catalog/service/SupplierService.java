package com.smartstock.module.catalog.service;

import com.smartstock.common.api.PageResponse;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.common.util.PaginationUtils;
import com.smartstock.module.catalog.dto.SupplierRequest;
import com.smartstock.module.catalog.dto.SupplierResponse;
import com.smartstock.module.catalog.entity.Supplier;
import com.smartstock.module.catalog.repository.SupplierRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Set;

/**
 * Service handling supplier CRUD, soft deletion, fuzzy search, and RBAC enforcement.
 */
@Service
public class SupplierService {

    private static final String DEFAULT_SORT = "createdAt,desc";
    private static final String DEFAULT_SQL_SORT_COLUMN = "created_at";
    private static final Map<String, String> SORT_COLUMN_MAP = Map.of(
            "id", "id",
            "code", "code",
            "name", "name",
            "phone", "phone",
            "taxCode", "tax_code",
            "isActive", "is_active",
            "createdAt", "created_at",
            "updatedAt", "updated_at"
    );
    private static final Set<String> ALLOWED_SORT_FIELDS = SORT_COLUMN_MAP.keySet();

    private final SupplierRepository supplierRepository;

    public SupplierService(SupplierRepository supplierRepository) {
        this.supplierRepository = supplierRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<SupplierResponse> listSuppliers(
            String keyword,
            boolean includeInactive,
            int page,
            int size,
            String sort
    ) {
        Pageable safePageable = PaginationUtils.buildPageable(page, size, sort, ALLOWED_SORT_FIELDS, DEFAULT_SORT);
        Pageable nativePageable = CatalogSupport.toNativePageable(safePageable, SORT_COLUMN_MAP, DEFAULT_SQL_SORT_COLUMN);

        Page<SupplierResponse> suppliers = supplierRepository
                .searchSuppliers(CatalogSupport.normalizeNullable(keyword), includeInactive, nativePageable)
                .map(SupplierResponse::from);
        return PageResponse.from(suppliers);
    }

    @Transactional(rollbackFor = Exception.class)
    public SupplierResponse createSupplier(SupplierRequest request) {
        String normalizedCode = CatalogSupport.normalizeUpperCode(request.code());
        if (supplierRepository.existsByCodeIgnoreCase(normalizedCode)) {
            throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "Mã nhà cung cấp đã tồn tại");
        }

        Supplier supplier = new Supplier(
                normalizedCode,
                request.name().trim(),
                CatalogSupport.normalizeNullable(request.phone()),
                CatalogSupport.normalizeNullable(request.email()),
                CatalogSupport.normalizeNullable(request.address()),
                CatalogSupport.normalizeNullable(request.taxCode()),
                CatalogSupport.normalizeNullable(request.note())
        );

        Supplier saved = supplierRepository.save(supplier);
        return SupplierResponse.from(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public SupplierResponse updateSupplier(UserPrincipal currentUser, Long id, SupplierRequest request) {
        CatalogSupport.requireAdmin(currentUser);
        Supplier supplier = findSupplierOrThrow(id);

        String normalizedCode = CatalogSupport.normalizeUpperCode(request.code());
        if (supplierRepository.existsByCodeIgnoreCaseAndIdNot(normalizedCode, id)) {
            throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "Mã nhà cung cấp đã tồn tại");
        }

        supplier.setCode(normalizedCode);
        supplier.setName(request.name().trim());
        supplier.setPhone(CatalogSupport.normalizeNullable(request.phone()));
        supplier.setEmail(CatalogSupport.normalizeNullable(request.email()));
        supplier.setAddress(CatalogSupport.normalizeNullable(request.address()));
        supplier.setTaxCode(CatalogSupport.normalizeNullable(request.taxCode()));
        supplier.setNote(CatalogSupport.normalizeNullable(request.note()));

        Supplier saved = supplierRepository.saveAndFlush(supplier);
        return SupplierResponse.from(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public void softDeleteSupplier(UserPrincipal currentUser, Long id) {
        CatalogSupport.requireAdmin(currentUser);
        Supplier supplier = findSupplierOrThrow(id);
        supplier.setIsActive(Boolean.FALSE);
        supplierRepository.save(supplier);
    }

    private Supplier findSupplierOrThrow(Long id) {
        return supplierRepository.findById(id)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy nhà cung cấp"
                ));
    }
}
