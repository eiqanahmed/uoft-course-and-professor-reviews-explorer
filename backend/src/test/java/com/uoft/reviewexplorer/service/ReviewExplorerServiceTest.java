package com.uoft.reviewexplorer.service;

import com.uoft.reviewexplorer.model.Professor;
import com.uoft.reviewexplorer.model.Review;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class ReviewExplorerServiceTest {
    private final GeminiSummaryService gemini = mock(GeminiSummaryService.class, withSettings().mockMaker(MockMakers.SUBCLASS));
    private final PostgresReviewStore store = mock(PostgresReviewStore.class, withSettings().mockMaker(MockMakers.SUBCLASS));
    private final ReviewExplorerService service = new ReviewExplorerService(gemini, store);

    @BeforeEach
    void loadFixture() throws Exception {
        when(store.enabled()).thenReturn(true);
        doAnswer(call -> {
            Map<Long, Professor> professors = call.getArgument(0);
            List<Review> reviews = call.getArgument(1);
            professors.put(1L, professor(1, "Ada Example", "Mathematics"));
            professors.put(2L, professor(2, "Grace Example", "Computer Science"));
            reviews.add(review(1, 1, "MAT235"));
            reviews.add(review(2, 2, "CSC108"));
            return null;
        }).when(store).load(any(), any());
        service.load();
    }

    // A lowercase course code should match only the requested course.
    @Test
    void detailedCourseSearchFindsOnlyTheRequestedCourse() {
        assertThat(results(service.search(Map.of("course", "mat235")), "courses"))
                .extracting(row -> row.get("courseCode")).containsExactly("MAT235");
    }

    // An explicit department course search should exclude professors and unrelated courses.
    @Test
    void departmentCourseSearchExcludesProfessorsAndOtherDepartments() {
        var response = service.search("computer science courses");
        assertThat(results(response, "courses"))
                .extracting(row -> row.get("courseCode")).containsExactly("CSC108");
        assertThat(results(response, "professors")).isEmpty();
    }

    // Search should return a regression-model score for a pair with no direct reviews.
    @Test
    void unseenCombinationReturnsPredictedScore() {
        var response = service.search(Map.of("course", "MAT235", "professor", "Grace Example"));
        assertThat(response.get("combinationPrediction")).isInstanceOfSatisfying(Map.class, prediction -> {
            assertThat(prediction.get("courseCode")).isEqualTo("MAT235");
            assertThat(prediction.get("professorId")).isEqualTo(2L);
            assertThat(prediction.get("experienceScore")).isInstanceOf(Double.class);
        });
    }

    // Reviewed pairs and courses with no reviews should not receive unseen-pair predictions.
    @Test
    void observedPairAndUnknownCourseDoNotReturnUnseenPredictions() {
        assertThat(service.search(Map.of("course", "MAT235", "professor", "Ada Example")))
                .doesNotContainKey("combinationPrediction");
        assertThat(service.search(Map.of("course", "MAT999", "professor", "Ada Example")))
                .doesNotContainKey("combinationPrediction");
        verifyNoInteractions(gemini);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> results(Map<String, Object> response, String key) {
        return (List<Map<String, Object>>) response.get(key);
    }

    private Professor professor(long id, String name, String department) {
        return new Professor(id, name, department, "University of Toronto", 5.0, 1, 100.0, 2.0, "");
    }

    static Review review(long id, long professorId, String course) {
        boolean math = professorId == 1;
        return new Review(id, professorId, math ? "Ada Example" : "Grace Example",
                math ? "Mathematics" : "Computer Science", course, course, "", null,
                5.0, 2.0, "Yes", "Unknown", "Yes", "A", "Unknown", "Clear lectures.", 0, 0);
    }
}
