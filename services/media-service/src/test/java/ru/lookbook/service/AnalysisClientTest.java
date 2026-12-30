package ru.lookbook.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import ru.contract.ai.model.Analysis;
import ru.contract.ai.model.Command;
import ru.lookbook.dto.PhotoRecipe;

/** Полный пакет из 24 предметов с наибольшими допустимыми масками. */
class AnalysisClientTest {
  @Test
  void maximumFrameRoundTrips() throws Exception {
    final var item =
        new Command()
            .action("ISOLATE")
            .kind("TEE")
            .color("BLUE")
            .region(new byte[512 * 512 / 8])
            .matte(new byte[320 * 320]);
    final var frame =
        new Analysis()
            .version(PhotoRecipe.VERSION)
            .modelSet(PhotoRecipe.MODEL_SET)
            .width(1200)
            .height(900)
            .steps(java.util.Collections.nCopies(24, item));
    final var json = new ObjectMapper();
    final byte[] bytes = json.writeValueAsBytes(frame);
    Assertions.assertThat(bytes.length).isBetween(4 * 1024 * 1024, 5 * 1024 * 1024);
    final var copy = json.readValue(bytes, Analysis.class);
    Assertions.assertThat(copy.getSteps()).hasSize(24);
    Assertions.assertThat(copy.getSteps().getLast().getMatte()).hasSize(320 * 320);
  }
}
