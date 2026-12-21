package com.example.own.global.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Utilities;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/** S3에 실제로 보내지 않고, 보낼 요청과 돌려줄 주소를 확인한다. */
class S3ImageStorageTest {

    final S3Client client = mock(S3Client.class);
    final S3Utilities utilities = S3Utilities.builder().region(Region.AP_NORTHEAST_2).build();

    @Test
    void 폴더_이름_무작위값_확장자로_키를_만들어_Content_Type과_함께_올리고_공개_주소를_준다() {
        S3ImageStorage storage = new S3ImageStorage(client, utilities, "own-images");
        UploadedImage image = new UploadedImage(TestImages.png(100), ImageType.PNG);

        String url = storage.store("profile", "7_1733148000", image);

        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(client).putObject(request.capture(), any(RequestBody.class));
        assertThat(request.getValue().bucket()).isEqualTo("own-images");
        String key = request.getValue().key();
        assertThat(key).matches("profile/7_1733148000_[0-9a-f]{32}\\.png");
        assertThat(request.getValue().contentType()).isEqualTo("image/png");
        assertThat(url).isEqualTo("https://own-images.s3.ap-northeast-2.amazonaws.com/" + key);
    }

    @Test
    void 같은_이름으로_두_번_올려도_키가_달라_덮어쓰지_않는다() {
        S3ImageStorage storage = new S3ImageStorage(client, utilities, "own-images");
        UploadedImage image = new UploadedImage(TestImages.jpeg(100), ImageType.JPEG);

        String first = storage.store("post", "7_1733148000", image);
        String second = storage.store("post", "7_1733148000", image);

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void 버킷_이름이_없으면_올리지_않고_실패한다() {
        S3ImageStorage storage = new S3ImageStorage(client, utilities, "");

        assertThatThrownBy(() -> storage.store("profile", "7_1", new UploadedImage(TestImages.jpeg(100), ImageType.JPEG)))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(client);
    }
}
