package com.example.data

import kotlinx.coroutines.flow.Flow

class ScanRepository(private val dao: ScanRecordDao) {
    val allRecords: Flow<List<ScanRecordEntity>> = dao.getAllRecords()

    suspend fun insert(record: ScanRecordEntity): Long = dao.insertRecord(record)

    suspend fun insertAll(records: List<ScanRecordEntity>) = dao.insertAll(records)

    suspend fun update(record: ScanRecordEntity) = dao.updateRecord(record)

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun clearAll() = dao.clearAll()
}
