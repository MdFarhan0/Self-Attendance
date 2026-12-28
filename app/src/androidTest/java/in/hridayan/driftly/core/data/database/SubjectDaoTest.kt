package `in`.hridayan.driftly.core.data.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.hridayan.driftly.core.data.model.SubjectEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Uses an in-memory database; the app's real data is never touched. */
@RunWith(AndroidJUnit4::class)
class SubjectDaoTest {

    private lateinit var db: SubjectDatabase
    private lateinit var dao: SubjectDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            SubjectDatabase::class.java
        ).build()
        dao = db.subjectDao()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun getSubjectById_emitsNullForMissingSubject() = runBlocking {
        assertNull(dao.getSubjectById(42).first())
    }

    @Test
    fun getSubjectById_emitsNullAfterObservedSubjectIsDeleted() = runBlocking {
        dao.insertSubject(SubjectEntity(subject = "Complex Analysis"))
        val id = dao.getAllSubjectsOnce().single().id

        // Previously this flow threw IllegalStateException once the row was deleted,
        // crashing the app when a subject was deleted from the home screen.
        val emissions = mutableListOf<SubjectEntity?>()
        val collector = launch {
            dao.getSubjectById(id).take(2).toList(emissions)
        }
        withTimeout(5_000) { while (emissions.isEmpty()) kotlinx.coroutines.delay(10) }
        dao.deleteSubject(id)
        withTimeout(5_000) { collector.join() }

        assertEquals("Complex Analysis", emissions[0]?.subject)
        assertNull(emissions[1])
    }
}
