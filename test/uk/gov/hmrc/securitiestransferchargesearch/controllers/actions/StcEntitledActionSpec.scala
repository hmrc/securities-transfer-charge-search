/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.securitiestransferchargesearch.controllers.actions

import org.apache.pekko.actor.ActorSystem
import org.apache.pekko.stream.Materializer
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.Configuration
import play.api.mvc.{BodyParsers, Results}
import play.api.test.Helpers.*
import play.api.test.{FakeRequest, Helpers}
import uk.gov.hmrc.auth.core.authorise.Predicate
import uk.gov.hmrc.auth.core.retrieve.Retrieval
import uk.gov.hmrc.auth.core.{AuthConnector, Enrolment, EnrolmentIdentifier, Enrolments, InsufficientEnrolments}
import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.securitiestransferchargesearch.config.AppConfig

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.{ExecutionContext, Future}

class StcEntitledActionSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {

  private implicit val system: ActorSystem = ActorSystem("StcEntitledActionSpec")
  private implicit val materializer: Materializer = Materializer.matFromSystem

  override def afterAll(): Unit = {
    system.terminate()
    super.afterAll()
  }

  private val appConfig = new AppConfig(Configuration.from(Map(
    "appName" -> "securities-transfer-charge-search",
    "microservice.services.etmp.url" -> "http://localhost",
    "microservice.search.recent-submissions.number-of-months" -> 18,
    "auth.stc-enrolment.key" -> "HMRC-STC-ORG",
    "auth.stc-enrolment.identifier" -> "STCID"
  )))

  private val stcId = "XASTC0012345678"

  private def actionFor(result: => Future[Enrolments]) =
    new StcEntitledAction(
      new AuthConnector {
        override def authorise[A](predicate: Predicate, retrieval: Retrieval[A])(implicit hc: HeaderCarrier, ec: ExecutionContext): Future[A] =
          result.asInstanceOf[Future[A]]
      },
      appConfig,
      new BodyParsers.Default(Helpers.stubPlayBodyParsers)
    )

  private def run(enrolments: => Future[Enrolments]) =
    actionFor(enrolments)(stcId)(_ => Results.Ok("reached")).apply(FakeRequest())

  "StcEntitledAction" should {

    "run the block when an activated enrolment has the requested STC ID" in {
      val result = run(Future.successful(Enrolments(Set(Enrolment("HMRC-STC-ORG", Seq(EnrolmentIdentifier("STCID", stcId)), "Activated")))))
      status(result) shouldBe OK
    }

    "return 403 when the enrolment has a different key" in {
      val result = run(Future.successful(Enrolments(Set(Enrolment("HMRC-OTHER-ORG", Seq(EnrolmentIdentifier("STCID", stcId)), "Activated")))))
      status(result) shouldBe FORBIDDEN
    }

    "return 403 when the enrolment has no STCID identifier" in {
      val result = run(Future.successful(Enrolments(Set(Enrolment("HMRC-STC-ORG", Seq(EnrolmentIdentifier("OTHER", stcId)), "Activated")))))
      status(result) shouldBe FORBIDDEN
    }

    "return 401 when auth raises an authorisation exception" in {
      val result = run(Future.failed(InsufficientEnrolments("nope")))
      status(result) shouldBe UNAUTHORIZED
    }
  }
}
