package svenmeier.coxswain.gym;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Test for {@link Program}.
 */
public class ProgramTest {

	@Test
	public void completionIsWeightedBySegmentDuration() {
		Program program = new Program("test");

		Segment first = program.getSegment(0);
		first.setDuration(60);

		Segment second = new Segment();
		second.setDuration(120);
		program.addSegment(second);

		assertEquals(0f, program.completion(first, 0f), 0.001f);
		assertEquals(1f / 3f, program.completion(first, 1f), 0.001f);
		assertEquals(2f / 3f, program.completion(second, 0.5f), 0.001f);
		assertEquals(1f, program.completion(second, 1f), 0.001f);
	}
}
