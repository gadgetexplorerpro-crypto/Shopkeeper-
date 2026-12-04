package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.AppointmentEntity
import com.example.data.local.entity.CustomerEntity
import com.example.data.local.entity.CustomerLedgerEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ServiceEntity
import com.example.data.local.entity.SupplierEntity
import com.example.data.local.entity.SupplierLedgerEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PartyExpenseServiceDao {
    // --- Customers ---
    @Query("SELECT * FROM customers WHERE isArchived = 0 ORDER BY name ASC")
    fun observeActiveCustomers(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers ORDER BY name ASC")
    suspend fun getAllCustomers(): List<CustomerEntity>

    @Query("SELECT COUNT(*) FROM customers WHERE isArchived = 0")
    suspend fun countActiveCustomers(): Int

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun getCustomerById(id: String): CustomerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomer(customer: CustomerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomers(customers: List<CustomerEntity>)

    @Query("UPDATE customers SET isArchived = 1, updatedAt = :updatedAt WHERE id = :customerId")
    suspend fun archiveCustomer(customerId: String, updatedAt: Long = System.currentTimeMillis())

    // --- Suppliers ---
    @Query("SELECT * FROM suppliers WHERE isArchived = 0 ORDER BY name ASC")
    fun observeActiveSuppliers(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    suspend fun getAllSuppliers(): List<SupplierEntity>

    @Query("SELECT * FROM suppliers WHERE id = :id LIMIT 1")
    suspend fun getSupplierById(id: String): SupplierEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSupplier(supplier: SupplierEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSuppliers(suppliers: List<SupplierEntity>)

    @Query("UPDATE suppliers SET isArchived = 1, updatedAt = :updatedAt WHERE id = :supplierId")
    suspend fun archiveSupplier(supplierId: String, updatedAt: Long = System.currentTimeMillis())

    // --- Customer Ledger ---
    @Query("SELECT * FROM customer_ledger ORDER BY entryDate DESC, createdAt DESC")
    fun observeAllCustomerLedger(): Flow<List<CustomerLedgerEntity>>

    @Query("SELECT * FROM customer_ledger WHERE customerId = :customerId ORDER BY entryDate DESC, createdAt DESC")
    fun observeCustomerLedger(customerId: String): Flow<List<CustomerLedgerEntity>>

    @Query("SELECT * FROM customer_ledger WHERE customerId = :customerId ORDER BY entryDate ASC, createdAt ASC")
    suspend fun getCustomerLedgerAscending(customerId: String): List<CustomerLedgerEntity>

    @Query("SELECT * FROM customer_ledger")
    suspend fun getAllCustomerLedger(): List<CustomerLedgerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomerLedgerEntry(entry: CustomerLedgerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomerLedgerEntries(entries: List<CustomerLedgerEntity>)

    // --- Supplier Ledger ---
    @Query("SELECT * FROM supplier_ledger ORDER BY entryDate DESC, createdAt DESC")
    fun observeAllSupplierLedger(): Flow<List<SupplierLedgerEntity>>

    @Query("SELECT * FROM supplier_ledger WHERE supplierId = :supplierId ORDER BY entryDate DESC, createdAt DESC")
    fun observeSupplierLedger(supplierId: String): Flow<List<SupplierLedgerEntity>>

    @Query("SELECT * FROM supplier_ledger WHERE supplierId = :supplierId ORDER BY entryDate ASC, createdAt ASC")
    suspend fun getSupplierLedgerAscending(supplierId: String): List<SupplierLedgerEntity>

    @Query("SELECT * FROM supplier_ledger")
    suspend fun getAllSupplierLedger(): List<SupplierLedgerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplierLedgerEntry(entry: SupplierLedgerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplierLedgerEntries(entries: List<SupplierLedgerEntity>)

    // --- Expenses ---
    @Query("SELECT * FROM expenses ORDER BY expenseDate DESC, createdAt DESC")
    fun observeAllExpenses(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses ORDER BY expenseDate DESC")
    suspend fun getAllExpenses(): List<ExpenseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(expense: ExpenseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpenses(expenses: List<ExpenseEntity>)

    @Query("DELETE FROM expenses WHERE id = :expenseId")
    suspend fun deleteExpense(expenseId: String)

    // --- Services & Appointments ---
    @Query("SELECT * FROM services WHERE isArchived = 0 ORDER BY name ASC")
    fun observeActiveServices(): Flow<List<ServiceEntity>>

    @Query("SELECT * FROM services ORDER BY name ASC")
    suspend fun getAllServices(): List<ServiceEntity>

    @Query("SELECT * FROM services WHERE id = :id LIMIT 1")
    suspend fun getServiceById(id: String): ServiceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertService(service: ServiceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertServices(services: List<ServiceEntity>)

    @Query("UPDATE services SET isArchived = 1, updatedAt = :updatedAt WHERE id = :serviceId")
    suspend fun archiveService(serviceId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("SELECT * FROM appointments ORDER BY scheduledAt DESC")
    fun observeAllAppointments(): Flow<List<AppointmentEntity>>

    @Query("SELECT * FROM appointments ORDER BY scheduledAt DESC")
    suspend fun getAllAppointments(): List<AppointmentEntity>

    @Query("SELECT * FROM appointments WHERE id = :id LIMIT 1")
    suspend fun getAppointmentById(id: String): AppointmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppointment(appointment: AppointmentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppointments(appointments: List<AppointmentEntity>)

    @Update
    suspend fun updateAppointment(appointment: AppointmentEntity)
}
