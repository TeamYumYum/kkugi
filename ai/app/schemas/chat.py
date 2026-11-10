"""Internal Spring → FastAPI chat request and safe pre-stream error."""
from pydantic import BaseModel, ConfigDict, StringConstraints
from typing import Annotated


class ChatQuestion(BaseModel):
    model_config = ConfigDict(extra='forbid', strict=True)
    question: Annotated[str, StringConstraints(strip_whitespace=True,min_length=1,max_length=1000)]


class ChatError(BaseModel):
    code: str
    message: str
