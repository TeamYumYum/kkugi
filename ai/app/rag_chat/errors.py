class ChatFailure(Exception):
    """Only this fixed set of errors crosses the internal HTTP boundary."""

    def __init__(self, code):
        self.code = code
        self.status, self.message = ERRORS[code]
        super().__init__(code)


ERRORS = {
    'INVALID_JSON': (400, 'JSON 본문을 읽을 수 없습니다.'),
    'NOT_ACCEPTABLE': (406, 'SSE 응답을 허용해 주세요.'),
    'UNSUPPORTED_MEDIA_TYPE': (415, 'JSON 본문이 필요합니다.'),
    'INVALID_INPUT': (422, '질문 또는 내부 요청 헤더가 올바르지 않습니다.'),
    'INPUT_LIMIT_EXCEEDED': (422, '모델 입력 한도를 초과했습니다.'),
    'RAG_NOT_READY': (503, '답변 자료를 준비하고 있습니다.'),
    'GENERATION_FAILED': (502, '답변을 생성할 수 없습니다.'),
    'ANSWER_VALIDATION_FAILED': (502, '답변의 내용과 근거를 확인할 수 없습니다.'),
    'CHAT_TIMEOUT': (504, '답변 제한 시간이 지났습니다.'),
    'INTERNAL_ERROR': (500, '답변을 처리하지 못했습니다.'),
}
