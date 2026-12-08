package com.uoft.reviewexplorer.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

class StudentExperiencePredictorTest {
    // The score should stop blending model predictions once it has 15 reviews.
    @Test
    void usesObservedEvidenceStartingAtFifteenReviews() throws Exception {
        var predictor = StudentExperiencePredictor.load();
        var reviews = LongStream.range(0, 16)
                .mapToObj(id -> ReviewExplorerServiceTest.review(id, 1, "MAT235"))
                .toList();

        assertThat(predictor.score(reviews.subList(0, 14), reviews)).isLessThan(5.0);
        assertThat(predictor.score(reviews.subList(0, 15), reviews)).isEqualTo(5.0);
        assertThat(predictor.score(reviews, reviews)).isEqualTo(5.0);
    }

    // Professor reviews alone should not produce a prediction for an unreviewed course.
    @Test
    void returnsNoPredictionWhenCourseHasNoReviews() throws Exception {
        var predictor = StudentExperiencePredictor.load();
        var reviews = List.of(ReviewExplorerServiceTest.review(1, 1, "MAT235"));
        assertThat(predictor.predictCourseProfessor("MAT999", 1, reviews)).isEmpty();
    }
}
